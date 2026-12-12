package com.nuvio.extensions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

class ExtensionContractsTest {
    private val manifest = Manifest(
        1, "community.example", "Example", "Description", "1.0.0", "Example author", "MIT",
        "main.js", sha256("example".encodeToByteArray()), API_VERSION,
        contributes = Contributions(
            listOf(SidebarContribution("main", "Example", "home")), listOf(ScreenContribution("home"))
        )
    )

    @Test fun validatesManifestAndRejectsInvalidPackageMetadata() {
        val json = extensionJson.encodeToString(Manifest.serializer(), manifest)
        assertEquals(manifest, parseManifest(json.encodeToByteArray()))
        val traversal = manifest.copy(entry = "../main.js")
        val futureSdk = manifest.copy(minApiVersion = "1.3.0")
        val unsupportedPermission = manifest.copy(permissions = listOf("android"))
        val invalidSidebar = manifest.copy(contributes = manifest.contributes.copy(
            sidebar = listOf(SidebarContribution("main", "Example", "missing"))
        ))
        for (invalid in listOf(traversal, futureSdk, unsupportedPermission, invalidSidebar)) {
            assertThrows(IllegalArgumentException::class.java) { validateManifest(invalid) }
        }
    }

    @Test fun catalogRequiresConsentAndDeclaredDestinations() {
        val search = manifest.copy(permissions = listOf("catalog.publish"))
        val full = search.copy(permissions = listOf("catalog.publish", "home.rows"))
        val link = CatalogLink("Title", "home")
        validateCatalog(search, listOf(link))
        validateCatalog(full, listOf(link.copy(home = true)))
        assertThrows(IllegalArgumentException::class.java) { validateCatalog(manifest, listOf(link)) }
        assertThrows(IllegalArgumentException::class.java) { validateCatalog(search, listOf(link.copy(home = true))) }
        for (bad in listOf(listOf(link, link), listOf(link.copy(screen = "missing")), listOf(link.copy(title = "a\nb")))) {
            assertThrows(IllegalArgumentException::class.java) { validateCatalog(full, bad) }
        }
    }

    @Test fun privateMediaFiltersAndRedactsPlaybackLocations() {
        val rows = (1..21).map { index ->
            LibraryItem("c$index", "Station $index", if (index % 2 == 0) "Even" else "Odd",
                "https://example.com/private/token/$index", "hls",
                listOf(Program("Past", 1, 2), Program("Current", 2, 8), Program("Next", 8, 12)))
        }
        val data = MediaLibrary(rows)
        val page = data.page(LibraryQuery(group = "Odd", offset = 8), 5)
        assertEquals(11, page.total)
        assertEquals(3, page.items.size)
        assertEquals(listOf("Current", "Next"), page.items.first().programs.map { it.title })
        assertFalse(extensionJson.encodeToString(LibraryPage.serializer(), page).contains("private"))
        assertEquals(listOf("c1"), data.select(LibraryQuery(text = "STATION 1", ids = listOf("c1", "c2"))).map { it.id })
        assertTrue(data.select(LibraryQuery(ids = emptyList())).isEmpty())
        assertThrows(IllegalArgumentException::class.java) { MediaLibrary(rows + rows.first()) }
        assertThrows(IllegalArgumentException::class.java) { MediaLibrary(listOf(rows.first().copy(url = "http://localhost"))) }
        assertThrows(IllegalArgumentException::class.java) { data.page(LibraryQuery(offset = -1), 0) }
    }

    @Test fun comparesSemanticVersionsAccordingToPrecedence() {
        val ordered = listOf("1.0.0-alpha", "1.0.0-alpha.1", "1.0.0-alpha.beta",
            "1.0.0-beta", "1.0.0-beta.2", "1.0.0-beta.11", "1.0.0-rc.1", "1.0.0", "1.1.0")
        assertTrue(ordered.map(Version::parse).zipWithNext().all { (left, right) -> left < right })
        assertEquals(Version.parse("1.0.0"), Version.parse("1.0.0+build"))
        assertThrows(IllegalArgumentException::class.java) { Version.parse("1.0.0-01") }
    }

    @Test fun grantsRequireOriginalAndNewOriginsToBeApproved() {
        val baseline = Grants(setOf("network"), setOf("https://public.example.com"))
        assertFalse(baseline.covers(baseline.copy(origins = baseline.origins + "https://other.example.com")))
        assertFalse(baseline.covers(baseline.copy(permissions = baseline.permissions + "player.play")))
        assertTrue(baseline.covers(Grants(emptySet(), emptySet())))
    }

    @Test fun validatesSignaturesAgainstExactManifestBytes() {
        val key = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val signed = manifest.copy(publisher = Publisher(Base64.getEncoder().encodeToString(key.public.encoded)))
        val bytes = extensionJson.encodeToString(Manifest.serializer(), signed).encodeToByteArray()
        val signature = Signature.getInstance("SHA256withECDSA").run {
            initSign(key.private)
            update(bytes)
            sign()
        }
        verifySignature(signed, bytes, signature)
        assertThrows(IllegalArgumentException::class.java) { verifySignature(signed, bytes + 32.toByte(), signature) }
    }

    @Test fun handlesGithubUrlsAndRejectsLocalTargets() {
        assertEquals("https://raw.githubusercontent.com/owner/repo/main/pkg/manifest.json",
            manifestUrl("https://github.com/owner/repo/tree/main/pkg").toString())
        assertEquals("https://raw.githubusercontent.com/owner/repo/HEAD/manifest.json",
            manifestUrl("https://github.com/owner/repo").toString())
        assertEquals("https://raw.githubusercontent.com/owner/repo/dev/pkg/manifest.json",
            manifestUrl("https://github.com/owner/repo/blob/dev/pkg/manifest.json").toString())
        listOf("http://example.com", "https://foo.local", "https://127.0.0.1",
            "https://example.com:444", "https://user@example.com", "https://[::1]").forEach {
            assertThrows(IllegalArgumentException::class.java) { publicUrl(it) }
        }
        listOf("127.0.0.1", "10.1.2.3", "100.64.0.8", "169.254.1.1", "192.168.2.3", "::1",
            "::ffff:127.0.0.1", "fe80::abcd", "fd00::1", "2002::1", "2001:db8::1").forEach {
            assertFalse(it, isPublicAddress(InetAddress.getByName(it)))
        }
        assertTrue(isPublicAddress(InetAddress.getByName("8.8.8.8")))
        assertTrue(isPublicAddress(InetAddress.getByName("2606:4700::1111")))
    }

    @Test fun validatesScreenShapeAndBlocksOutOfScopeNavigation() {
        val button = ScreenNode("button", "open", "Open", action = ScreenAction("navigate", "home"))
        val screen = ScreenNode("screen", children = listOf(button))
        assertEquals(screen, validateScreen(screen, setOf("home")))
        assertThrows(IllegalArgumentException::class.java) { validateScreen(screen, setOf("other")) }
        assertThrows(IllegalArgumentException::class.java) {
            validateScreen(screen.copy(children = listOf(button, button)), setOf("home"))
        }
        assertThrows(IllegalArgumentException::class.java) { boundedJson("[".repeat(33) + "]".repeat(33), 1000) }
    }
}
