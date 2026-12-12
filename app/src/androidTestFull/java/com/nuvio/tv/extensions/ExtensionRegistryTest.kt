package com.nuvio.tv.extensions

import android.content.Context
import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import com.nuvio.extensions.API_VERSION
import com.nuvio.extensions.Contributions
import com.nuvio.extensions.ExtensionPackage
import com.nuvio.extensions.Manifest
import com.nuvio.extensions.Origins
import com.nuvio.extensions.ScreenContribution
import com.nuvio.extensions.sha256
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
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
}
