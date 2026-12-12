package com.nuvio.extensions

import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

fun isPublicAddress(address: InetAddress): Boolean {
    val bytes = address.address.map { it.toInt() and 255 }
    val (a, b, c) = bytes
    if (bytes.size == 16) {
        // Only globally assigned IPv6 unicast. Exclude special-purpose space, documentation and 6to4.
        return a in 0x20..0x3f &&
            !(a == 0x20 && (b == 0x02 || b == 0x01 && (c <= 0x01 || c == 0x0d && bytes[3] == 0xb8))) &&
            !(a == 0x3f && b == 0xff && c <= 0x0f)
    }
    return a in 1..223 && a != 10 && a != 127 &&
        !(a == 100 && b in 64..127) && !(a == 169 && b == 254) &&
        !(a == 172 && b in 16..31) && !(a == 192 && (b == 168 || b == 0 && c in setOf(0, 2) || b == 88 && c == 99)) &&
        !(a == 198 && (b == 18 || b == 19 || b == 51 && c == 100)) &&
        !(a == 203 && b == 0 && c == 113)
}

class ExtensionNetwork {
    private val transport = OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .cookieJar(CookieJar.NO_COOKIES)
        .dns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                val addresses = Dns.SYSTEM.lookup(hostname)
                if (addresses.isEmpty() || addresses.any { !isPublicAddress(it) }) {
                    throw UnknownHostException("Only public DNS answers are allowed")
                }
                return addresses
            }
        })
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    fun playbackClient(origins: Set<String>, stillAuthorized: () -> Boolean): OkHttpClient =
        transport.newBuilder().addInterceptor { chain ->
            val request = chain.request()
            if (!stillAuthorized() || request.method != "GET" || request.url.origin() !in origins ||
                runCatching { publicUrl(request.url.toString()) }.isFailure) {
                throw IOException("Extension media request denied")
            }
            chain.proceed(request)
        }.build()

    fun get(url: HttpUrl, limit: Int, origins: Set<String>): Download {
        require(publicUrl(url.toString()).origin() in origins) { "Request origin is not approved" }
        val call = transport.newCall(Request.Builder().url(url).get().build())
        call.timeout().timeout(10, TimeUnit.SECONDS)
        call.execute().use { response ->
            val body = response.body
            if (!response.isSuccessful || body == null) return Download(response.code, ByteArray(0))
            val source = body.source()
            if (body.contentLength() > limit || source.request(limit.toLong() + 1)) {
                throw IOException("Response exceeds the extension size limit")
            }
            return Download(response.code, source.readByteArray())
        }
    }

    private fun download(url: HttpUrl, limit: Int): ByteArray {
        val result = get(url, limit, setOf(url.origin()))
        require(result.status == 200) { "Download failed (HTTP ${result.status})" }
        return result.bytes
    }

    fun fetchPackage(input: String): ExtensionPackage {
        val source = manifestUrl(input)
        val bytes = download(source, MAX_MANIFEST_BYTES)
        val manifest = parseManifest(bytes)
        if (manifest.publisher != null) {
            val signatureUrl = source.newBuilder().setPathSegment(source.pathSize - 1, source.pathSegments.last() + ".sig").build()
            verifySignature(manifest, bytes, download(signatureUrl, 104))
        }
        val entry = checkNotNull(source.resolve(manifest.entry))
        val script = download(entry, MAX_SCRIPT_BYTES)
        return assemblePackage(source.toString(), manifest, script)
    }

    fun fetchIndex(input: String): MarketplaceIndex {
        val url = publicUrl(input.trim())
        return parseIndex(download(url, 96 * 1024))
    }
}

data class Download(val status: Int, val bytes: ByteArray)
