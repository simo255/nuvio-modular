package com.nuvio.tv.extensions

import android.content.Context
import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import com.nuvio.extensions.API_VERSION
import com.nuvio.extensions.Contributions
import com.nuvio.extensions.ExtensionNetwork
import com.nuvio.extensions.ExtensionPackage
import com.nuvio.extensions.Manifest
import com.nuvio.extensions.Origins
import com.nuvio.extensions.ScreenContribution
import com.nuvio.extensions.ScreenNode
import com.nuvio.extensions.extensionJson
import com.nuvio.extensions.readLocalPackage
import com.nuvio.extensions.sha256
import com.nuvio.extensions.validateScreen
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Base64
import java.util.UUID

class ExtensionRegistryTest {
    private fun packageVersion(version: String, extraPermission: Boolean = false): ExtensionPackage {
        val bundle = "\"use strict\";"
        val manifest = Manifest(
            1, "test.fixture", "Fixture extension", "Checks transactional upgrades and grants.",
            version, "Nuvio tests", "GPL-3.0-or-later", "main.js",
            sha256(bundle.encodeToByteArray()), API_VERSION,
            permissions = if (extraPermission) listOf("storage", "network") else listOf("storage"),
            network = if (extraPermission) Origins(listOf("https://example.com")) else Origins(),
            contributes = Contributions(screens = listOf(ScreenContribution("home")))
        )
        return ExtensionPackage("https://example.com/manifest.json", manifest, bundle)
    }

    @Test fun packagesPersistAcrossRestartAndProfileGrantsDoNotExpandOnUpdate() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val testRoot = File(app.cacheDir, "extension-registry-${UUID.randomUUID()}")
        val context = object : ContextWrapper(app) {
            override fun getNoBackupFilesDir(): File = testRoot
        }
        try {
            val registry = ExtensionRegistry(context)
            val initial = packageVersion("1.0.0")
            val update = packageVersion("1.1.0", true)
            val id = initial.manifest.id
            registry.install(initial, 1, null)
            registry.setEnabled(id, 2, initial, true)
            val primaryAccess = checkNotNull(registry.active(id, 1))
            val otherAccess = checkNotNull(registry.active(id, 2))
            registry.storage(primaryAccess, "key", "primary data", true)
            assertNull(registry.storage(otherAccess, "key", null, false))
            registry.storage(otherAccess, "key", "secondary data", true)

            val foreignUpdate = update.copy(source = "https://other.example.com/manifest.json")
            assertTrue(runCatching { registry.install(foreignUpdate, 1, initial) }.isFailure)
            assertEquals(initial, registry.active(id, 1)?.extension)
            registry.install(update, 1, initial)
            assertEquals(update, registry.active(id, 1)?.extension)
            assertNull(registry.active(id, 2))
            assertTrue(runCatching { registry.storage(otherAccess, "key", null, false) }.isFailure)

            val reopened = ExtensionRegistry(context)
            reopened.initialize()
            assertEquals(update, reopened.active(id, 1)?.extension)
            reopened.rollback(id, 1, update)
            assertEquals(initial, reopened.active(id, 1)?.extension)
            assertNotNull(reopened.active(id, 2))
            reopened.setSafeMode(1, true)
            assertNull(reopened.active(id, 1))
            reopened.setSafeMode(1, false)
            reopened.deleteProfile(2)
            assertNull(reopened.active(id, 2))
            reopened.setEnabled(id, 2, initial, true)
            assertNull(reopened.storage(checkNotNull(reopened.active(id, 2)), "key", null, false))
            reopened.uninstall(id, 1, initial)
            assertFalse(id in reopened.state.value.extensions)
        } finally {
            testRoot.deleteRecursively()
        }
    }

    @Test fun catalogsAreProfileScopedAndRevoked() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val testRoot = File(app.cacheDir, "extension-catalog-${UUID.randomUUID()}")
        val context = object : ContextWrapper(app) {
            override fun getNoBackupFilesDir(): File = testRoot
        }
        try {
            val registry = ExtensionRegistry(context)
            val original = packageVersion("1.0.0")
            val pkg = original.copy(manifest = original.manifest.copy(permissions = listOf("catalog.publish")))
            val id = pkg.manifest.id
            registry.install(pkg, 1, null)
            registry.setEnabled(id, 2, pkg, true)
            val access = checkNotNull(registry.active(id, 2))
            val entries = listOf(com.nuvio.extensions.CatalogLink("Sample", "home"))
            registry.publishCatalog(access, entries)
            val reopened = ExtensionRegistry(context)
            reopened.initialize()
            fun catalogs() = reopened.state.value.extensions.getValue(id).catalogs
            assertEquals(mapOf(2 to entries), catalogs())
            reopened.setEnabled(id, 2, pkg, false)
            assertTrue(catalogs().isEmpty())
            assertTrue(runCatching { reopened.publishCatalog(access, entries) }.isFailure)
        } finally {
            testRoot.deleteRecursively()
        }
    }

    @Test fun privateLibrarySurvivesRestartAndStaysProfileScoped() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(app.cacheDir, "media-${UUID.randomUUID()}")
        val context = object : ContextWrapper(app) {
            override fun getNoBackupFilesDir(): File = root
        }
        try {
            val registry = ExtensionRegistry(context)
            val base = packageVersion("1.0.0", true)
            val pkg = base.copy(manifest = base.manifest.copy(permissions = listOf("library.read", "player.play")))
            val id = pkg.manifest.id
            registry.install(pkg, 1, null)
            registry.setEnabled(id, 2, pkg, true)
            val token = checkNotNull(registry.active(id, 1))
            val content = """[{"id":"news","group":"Local","title":"News","url":"https://example.com/private-path","format":"hls"}]"""
            registry.replaceLibrary(token, content.encodeToByteArray())
            assertTrue(runCatching { registry.library(token) }.isFailure)
            assertFalse(root.walk().first { it.extension == "bin" }.readText().contains("private-path"))
            val next = ExtensionRegistry(context)
            next.initialize()
            val current = checkNotNull(next.active(id, 1))
            assertEquals("news", next.library(current).items.single().id)
            assertTrue(next.library(checkNotNull(next.active(id, 2))).items.isEmpty())
            next.replaceLibrary(current, null)
            assertFalse(root.walk().any { it.extension == "bin" })
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun independentlyPackagedScriptCanRenderAndPersistAnAction() = runBlocking {
        assumeTrue(ScriptSandboxFactory.supported())
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val testRoot = File(app.cacheDir, "extension-session-${UUID.randomUUID()}")
        val context = object : ContextWrapper(app) {
            override fun getNoBackupFilesDir(): File = testRoot
        }
        val script = """
            nuvio.extension.onActivate(async () => {
                nuvio.state.set("count", Number(await nuvio.storage.get("count") || "0"));
            });
            nuvio.ui.registerScreen("home", () => ({
                type: "screen", children: [
                    { type: "text", text: "Count " + nuvio.state.get("count") },
                    { type: "button", id: "plus", text: "Add", action: { type: "event", target: "add" } }
                ]
            }));
            nuvio.events.on("add", async () => {
                const value = nuvio.state.get("count") + 1;
                await nuvio.storage.set("count", String(value));
                nuvio.state.set("count", value);
            });
        """.trimIndent().encodeToByteArray()
        val manifest = packageVersion("1.0.0").manifest.copy(sha256 = sha256(script))
        val encoder = Base64.getEncoder()
        val pkg = readLocalPackage(buildJsonObject {
            put("manifest", encoder.encodeToString(extensionJson.encodeToString(Manifest.serializer(), manifest).encodeToByteArray()))
            put("bundle", encoder.encodeToString(script))
        }.toString().encodeToByteArray())
        try {
            val registry = ExtensionRegistry(context)
            registry.install(pkg, 1, null)
            val access = checkNotNull(registry.active(manifest.id, 1))
            val sandbox = ScriptSandboxFactory.open(app)
            ExtensionSession(sandbox, access, registry, ExtensionNetwork(),
                authorized = { registry.active(manifest.id, 1) == access },
                onMedia = { error("Unexpected playback request") }, onMessage = {}
            ).use { runtime ->
                runtime.start(app)
                suspend fun screen(): ScreenNode = validateScreen(
                    extensionJson.decodeFromJsonElement(runtime.dispatch("render", "home")), setOf("home")
                )
                assertEquals("Count 0", screen().children.first().text)
                runtime.dispatch("event", "add")
                assertEquals("Count 1", screen().children.first().text)
                assertEquals("1", registry.storage(access, "count", null, false))
            }
        } finally {
            testRoot.deleteRecursively()
        }
    }
}
