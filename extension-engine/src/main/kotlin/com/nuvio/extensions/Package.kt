package com.nuvio.extensions

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

const val API_VERSION = "1.2.0"
const val MAX_MANIFEST_BYTES = 24 * 1024
const val MAX_SCRIPT_BYTES = 128 * 1024

val extensionJson = Json { encodeDefaults = true }
private val extensionId = Regex("[a-z][a-z0-9-]{0,19}(\\.[a-z][a-z0-9-]{0,19}){1,3}")
val contributionId = Regex("[a-z][a-z0-9-]{0,31}")
private val packagePath = Regex("[a-zA-Z0-9_-]+(?:/[a-zA-Z0-9_-]+){0,3}\\.js")
private val hexHash = Regex("[a-f0-9]{64}")

enum class Capability(val id: String, val permission: String? = null) {
    EXTENSION("extension"), DISCOVERY("capabilities"), UI("ui"), STATE("state"),
    EVENTS("events"), NAVIGATION("navigation"), LOGGER("logger"),
    STORAGE("storage", "storage"), HTTP("http", "network"), PLAYER("player", "player.play"),
    SETTINGS("settings", "storage"), NOTIFICATIONS("notifications", "notifications"), HOME("home", "home.rows"),
    CATALOG("catalog", "catalog.publish"), LIBRARY("library", "library.read");

    companion object {
        val permissions = entries.mapNotNull { it.permission }.toSet()
    }
}

@Serializable
data class Manifest(
    val manifestVersion: Int,
    val id: String,
    val name: String,
    val description: String,
    val version: String,
    val author: String,
    val license: String,
    val entry: String,
    val sha256: String,
    val minApiVersion: String,
    val permissions: List<String> = emptyList(),
    val network: Origins = Origins(),
    val contributes: Contributions = Contributions(),
    val publisher: Publisher? = null,
    val category: String = "Other"
)

@Serializable data class Origins(val allowedOrigins: List<String> = emptyList())
@Serializable data class Publisher(val publicKey: String)
@Serializable data class Contributions(
    val sidebar: List<SidebarContribution> = emptyList(),
    val screens: List<ScreenContribution> = emptyList(),
    val home: List<HomeContribution> = emptyList()
)
@Serializable data class SidebarContribution(val id: String, val label: String, val screen: String, val icon: String = "extension")
@Serializable data class ScreenContribution(val id: String)
@Serializable data class HomeContribution(val id: String, val title: String, val screen: String)

@Serializable
data class CatalogLink(val title: String, val screen: String, val home: Boolean = false)

fun validateCatalog(manifest: Manifest, links: List<CatalogLink>) {
    require("catalog.publish" in manifest.permissions)
    require(links.size <= 16 && links.distinctBy { it.screen }.size == links.size)
    val screens = manifest.contributes.screens.map { it.id }.toSet()
    require(links.all { validText(it.title, 64) && it.screen in screens })
    require(links.none { it.home } || "home.rows" in manifest.permissions)
}

@Serializable
data class ExtensionPackage(val source: String, val manifest: Manifest, val script: String) {
    val publisherFingerprint: String?
        get() = manifest.publisher?.let { sha256(Base64.getDecoder().decode(it.publicKey)) }
}

@Serializable
data class Grants(val permissions: Set<String>, val origins: Set<String>) {
    fun covers(required: Grants): Boolean =
        permissions.containsAll(required.permissions) && origins.containsAll(required.origins)

    companion object {
        fun required(manifest: Manifest) = Grants(
            manifest.permissions.toSet(), manifest.network.allowedOrigins.toSet()
        )
    }
}

data class Version(val major: Int, val minor: Int, val patch: Int, val prerelease: List<String>) : Comparable<Version> {
    override fun compareTo(other: Version): Int {
        val core = compareValuesBy(this, other, Version::major, Version::minor, Version::patch)
        if (core != 0 || prerelease == other.prerelease) return core
        if (prerelease.isEmpty()) return 1
        if (other.prerelease.isEmpty()) return -1
        prerelease.zip(other.prerelease).forEach { (left, right) ->
            if (left != right) {
                val numericLeft = left.all(Char::isDigit)
                val numericRight = right.all(Char::isDigit)
                return when {
                    numericLeft && numericRight -> compareValuesBy(left, right, String::length, { it })
                    numericLeft -> -1
                    numericRight -> 1
                    else -> left.compareTo(right)
                }
            }
        }
        return prerelease.size.compareTo(other.prerelease.size)
    }

    companion object {
        private val pattern = Regex("(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})(?:-([0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*))?(?:\\+([0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*))?")

        fun parse(value: String): Version {
            val match = value.takeIf { it.length <= 96 }?.let(pattern::matchEntire)
                ?: error("Invalid semantic version")
            val prerelease = match.groupValues[4].takeIf(String::isNotEmpty)?.split('.') ?: emptyList()
            require(prerelease.none { it.length > 1 && it.startsWith('0') && it.all(Char::isDigit) }) {
                "Invalid numeric prerelease identifier"
            }
            return Version(match.groupValues[1].toInt(), match.groupValues[2].toInt(), match.groupValues[3].toInt(), prerelease)
        }
    }
}

fun validText(value: String, max: Int): Boolean =
    value.isNotBlank() && value.length <= max &&
        value.none { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }

fun parseManifest(bytes: ByteArray): Manifest {
    require(bytes.size in 1..MAX_MANIFEST_BYTES) { "Invalid manifest size" }
    return extensionJson.decodeFromString<Manifest>(
        boundedJson(bytes.decodeToString(throwOnInvalidSequence = true), MAX_MANIFEST_BYTES)
    )
        .also(::validateManifest)
}

fun validateManifest(manifest: Manifest) {
    require(manifest.manifestVersion == 1 && extensionId.matches(manifest.id)) { "Unsupported manifest or extension ID" }
    require(validText(manifest.name, 48) && validText(manifest.author, 64) &&
        validText(manifest.description, 480) && validText(manifest.license, 48) && validText(manifest.category, 32)) {
        "Invalid extension metadata"
    }
    Version.parse(manifest.version)
    val minimum = Version.parse(manifest.minApiVersion)
    val host = Version.parse(API_VERSION)
    require(minimum.major == host.major && minimum <= host) { "Extension requires an incompatible SDK" }
    require(manifest.entry.length <= 128 && packagePath.matches(manifest.entry) && hexHash.matches(manifest.sha256)) {
        "Invalid bundle path or SHA-256"
    }
    require(manifest.permissions.size == manifest.permissions.toSet().size &&
        manifest.permissions.all(Capability.permissions::contains)) { "Invalid permission list" }
    val origins = manifest.network.allowedOrigins
    if ("library.read" in manifest.permissions) {
        require("player.play" in manifest.permissions && "network" !in manifest.permissions)
    }
    require(origins.size <= 12 && origins.distinct().size == origins.size &&
        origins.all { runCatching { publicUrl(it).origin() == it }.getOrDefault(false) }) { "Invalid HTTPS origin list" }
    require(origins.isNotEmpty() == manifest.permissions.any { it == "network" || it == "player.play" }) {
        "Network and playback permissions require allowed origins"
    }
    val screens = manifest.contributes.screens.map(ScreenContribution::id)
    val sidebar = manifest.contributes.sidebar
    require(screens.size in 1..16 && screens.distinct().size == screens.size && screens.all(contributionId::matches) &&
        sidebar.size <= 2 && sidebar.map { it.id }.distinct().size == sidebar.size &&
        sidebar.map { it.screen }.distinct().size == sidebar.size &&
        sidebar.all { contributionId.matches(it.id) && it.screen in screens && validText(it.label, 28) && it.icon == "extension" }) {
        "Invalid screen or sidebar contributions"
    }
    val home = manifest.contributes.home
    require(home.size <= 2 && (home.isEmpty() || "home.rows" in manifest.permissions) &&
        home.map { it.id }.distinct().size == home.size &&
        home.all { contributionId.matches(it.id) && validText(it.title, 42) && it.screen in screens }) {
        "Invalid home contributions"
    }
    manifest.publisher?.let { parsePublisherKey(it.publicKey) }
}

fun publicUrl(value: String): HttpUrl {
    require(value.length in 1..2048 && value.startsWith("https://") &&
        value.none { it.isWhitespace() || it.isISOControl() || it == '\\' }) { "An HTTPS URL is required" }
    val url = value.toHttpUrlOrNull() ?: error("Invalid URL")
    require(url.port == 443 && url.username.isEmpty() && url.password.isEmpty() && url.fragment == null &&
        url.host.contains('.') && !url.host.endsWith('.') && url.host.last().isLetter() &&
        url.host.substringAfterLast('.') !in setOf("local", "localhost", "internal", "test", "invalid", "onion")) {
        "A public HTTPS hostname is required"
    }
    return url
}

fun HttpUrl.origin() = "https://$host"

fun manifestUrl(input: String): HttpUrl {
    val url = publicUrl(input.trim())
    if (url.host != "github.com") return url
    val parts = url.pathSegments.dropLastWhile(String::isEmpty)
    val segment = Regex("[A-Za-z0-9_.-]{1,100}")
    require(parts.size >= 2 && url.query == null &&
        parts.all { segment.matches(it) && it != "." && it != ".." }) { "Invalid GitHub repository URL" }
    val owner = parts[0]
    val repository = parts[1].removeSuffix(".git")
    require(repository.isNotEmpty()) { "Missing GitHub repository name" }
    val path = when {
        parts.size == 2 -> listOf("HEAD", "manifest.json")
        parts.size >= 4 && parts[2] == "tree" -> parts.drop(3) + "manifest.json"
        parts.size >= 5 && parts[2] == "blob" -> parts.drop(3)
        else -> error("Use a GitHub repository root, a simple branch, or a manifest URL")
    }
    return publicUrl("https://raw.githubusercontent.com/" + (listOf(owner, repository) + path).joinToString("/"))
}

fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
    .digest(bytes).joinToString("") { "%02x".format(it) }

const val MAX_LOCAL_PACKAGE_BYTES = 220 * 1024

@Serializable
private data class LocalPackage(val manifest: String, val bundle: String, val signature: String? = null)

fun readLocalPackage(bytes: ByteArray): ExtensionPackage {
    require(bytes.size in 1..MAX_LOCAL_PACKAGE_BYTES)
    val local = extensionJson.decodeFromString<LocalPackage>(
        boundedJson(bytes.decodeToString(throwOnInvalidSequence = true), MAX_LOCAL_PACKAGE_BYTES)
    )
    val decoder = Base64.getDecoder()
    val manifestBytes = decoder.decode(local.manifest)
    val manifest = parseManifest(manifestBytes)
    if (manifest.publisher != null) verifySignature(manifest, manifestBytes, decoder.decode(checkNotNull(local.signature)))
    return assemblePackage("development://${manifest.id}", manifest, decoder.decode(local.bundle))
}

fun assemblePackage(source: String, manifest: Manifest, script: ByteArray): ExtensionPackage {
    require(script.size in 1..MAX_SCRIPT_BYTES && sha256(script) == manifest.sha256) { "Bundle SHA-256 mismatch" }
    return ExtensionPackage(source, manifest, script.decodeToString(throwOnInvalidSequence = true))
}

private fun parsePublisherKey(encoded: String): ECPublicKey {
    require(encoded.length <= 160) { "Invalid publisher key" }
    val der = Base64.getDecoder().decode(encoded)
    require(Base64.getEncoder().encodeToString(der) == encoded) { "Invalid publisher key encoding" }
    val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(der)) as? ECPublicKey
        ?: error("Invalid publisher EC key")
    val parameters = java.security.AlgorithmParameters.getInstance("EC")
    parameters.init(ECGenParameterSpec("secp256r1"))
    val expected = parameters.getParameterSpec(ECParameterSpec::class.java)
    require(key.params.curve == expected.curve && key.params.generator == expected.generator &&
        key.params.order == expected.order && key.params.cofactor == expected.cofactor) { "Publisher key must use P-256" }
    return key
}

fun verifySignature(manifest: Manifest, payload: ByteArray, signature: ByteArray) {
    val publisher = checkNotNull(manifest.publisher)
    require(signature.size in 1..104) { "Invalid publisher signature" }
    val verifier = Signature.getInstance("SHA256withECDSA")
    verifier.initVerify(parsePublisherKey(publisher.publicKey))
    verifier.update(payload)
    require(verifier.verify(signature)) { "Publisher signature verification failed" }
}
