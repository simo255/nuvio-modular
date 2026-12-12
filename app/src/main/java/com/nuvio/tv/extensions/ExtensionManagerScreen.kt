package com.nuvio.tv.extensions

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nuvio.extensions.ExtensionPackage
import com.nuvio.extensions.MAX_LOCAL_PACKAGE_BYTES
import com.nuvio.extensions.MAX_LIBRARY_BYTES
import com.nuvio.extensions.parseLibrary
import com.nuvio.extensions.MarketplaceEntry
import com.nuvio.extensions.MarketplaceIndex
import com.nuvio.extensions.Version
import com.nuvio.extensions.publicUrl
import com.nuvio.extensions.readLocalPackage
import com.nuvio.tv.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

private data class PendingApproval(val pkg: ExtensionPackage, val installed: ExtensionPackage?)
private class LibraryReview(val token: ExtensionAccess, val bytes: ByteArray?, val summary: String)

@Composable
internal fun ExtensionManagerScreen(open: (String, String) -> Unit) {
    val host = LocalExtensionHost.current ?: return
    val snapshot by host.registry.state.collectAsState()
    val profile by host.profiles.activeProfileId.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val firstFocus = remember { FocusRequester() }
    val indexes = remember { mutableStateMapOf<String, MarketplaceIndex>() }
    var url by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var marketplace by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var action by remember(profile) { mutableStateOf<PendingApproval?>(null) }
    var uninstall by remember(profile) { mutableStateOf<ExtensionPackage?>(null) }
    var libraryReview by remember(profile) { mutableStateOf<LibraryReview?>(null) }
    val primary = profile == 1

    suspend fun refreshIndexes() {
        var failed = 0
        for (source in host.registry.state.value.repositories) {
            try {
                indexes[source] = withContext(Dispatchers.IO) { host.network.fetchIndex(source) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failed++
            }
        }
        if (failed > 0) status = "$failed marketplace repositories could not be refreshed."
    }

    fun runOperation(failure: String, task: suspend () -> Unit) {
        if (busy) return
        val initiatedBy = profile
        busy = true
        status = null
        scope.launch {
            try {
                check(host.profiles.activeProfileId.value == initiatedBy)
                host.registry.initialize()
                task()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                status = failure
            } finally {
                busy = false
            }
        }
    }

    fun requestInstall(source: String, current: ExtensionPackage? = null, listing: MarketplaceEntry? = null) =
        runOperation("Cannot read this package. Check the source, compatibility, signature and bundle hash.") {
            val pkg = withContext(Dispatchers.IO) { host.network.fetchPackage(source) }
            require(listing == null || listing.id == pkg.manifest.id)
            check(profile == host.profiles.activeProfileId.value)
            if (current == null || Version.parse(pkg.manifest.version) > Version.parse(current.manifest.version)) {
                action = PendingApproval(pkg, current)
            } else {
                status = "You already have the newest available version."
            }
        }

    fun reviewLocal(openStream: () -> java.io.InputStream?) {
        if (BuildConfig.IS_DEBUG_BUILD && primary) {
            runOperation("Could not import the development package.") {
                val pkg = withContext(Dispatchers.IO) {
                    checkNotNull(openStream()).use { input ->
                        val output = ByteArrayOutputStream()
                        val chunk = ByteArray(8192)
                        while (true) {
                            val count = input.read(chunk)
                            if (count < 0) break
                            require(output.size() + count <= MAX_LOCAL_PACKAGE_BYTES)
                            output.write(chunk, 0, count)
                        }
                        readLocalPackage(output.toByteArray())
                    }
                }
                check(host.profiles.activeProfileId.value == profile)
                action = PendingApproval(pkg, host.registry.state.value.extensions[pkg.manifest.id]?.current)
            }
        }
    }

    val importLocal = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) reviewLocal { context.contentResolver.openInputStream(uri) }
    }

    LaunchedEffect(Unit) {
        firstFocus.requestFocus()
        try {
            host.registry.initialize()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            status = "The extension registry could not be read."
        }
    }

    val listings = indexes.entries.sortedBy { it.key }.flatMap { (source, index) ->
        index.extensions.map { Triple(source, index.name, it) }
    }
    val categories = listings.map { it.third.category }.distinct().sorted()
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 36.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item("header") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Extensions", style = MaterialTheme.typography.headlineMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = { marketplace = false }, modifier = Modifier.focusRequester(firstFocus)) { Text("Installed") }
                    Button(onClick = {
                        marketplace = true
                        if (indexes.isEmpty()) runOperation("Marketplace could not be loaded.") { refreshIndexes() }
                    }) { Text("Marketplace") }
                    if (primary) Button(
                        onClick = { runOperation("Could not change safe mode.") { host.registry.setSafeMode(profile, !snapshot.safeMode) } },
                        enabled = !busy
                    ) { Text(if (snapshot.safeMode) "Turn off safe mode" else "Turn on safe mode") }
                }
                if (snapshot.safeMode) Text("Safe mode is on. Extension screens and playback are disabled.")
                if (!ScriptSandboxFactory.supported()) Text("This device has no compatible JavaScript sandbox.")
                if (busy) Text("Working…")
                status?.let { Text(it) }
            }
        }
        if (primary) item("install-url") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(url, { url = it.take(2048) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(if (marketplace) "Repository index URL" else "GitHub repository or manifest URL") })
                Button(enabled = !busy && url.isNotBlank(), onClick = {
                    if (marketplace) {
                        val input = url
                        runOperation("Cannot add this marketplace repository.") {
                            val indexUrl = publicUrl(input.trim()).toString()
                            val index = withContext(Dispatchers.IO) { host.network.fetchIndex(indexUrl) }
                            check(host.profiles.activeProfileId.value == profile)
                            host.registry.setRepository(profile, indexUrl, true)
                            indexes[indexUrl] = index
                            url = ""
                        }
                    } else requestInstall(url)
                }) { Text(if (marketplace) "Add repository" else "Review installation") }
                if (!marketplace && BuildConfig.IS_DEBUG_BUILD) Button(
                    onClick = {
                        try {
                            importLocal.launch(arrayOf("application/json"))
                        } catch (_: android.content.ActivityNotFoundException) {
                            status = "This device does not provide a document picker."
                        }
                    },
                    enabled = !busy
                ) { Text("Import development package") }
                if (!marketplace && BuildConfig.IS_DEBUG_BUILD && BuildConfig.DEBUG) Button(
                    onClick = { reviewLocal { context.cacheDir.resolve("extension.nuvio.json").inputStream() } },
                    enabled = !busy
                ) { Text("Review package from ADB") }
            }
        }
        if (marketplace) {
            item("marketplace-controls") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(search, { search = it.take(64) }, modifier = Modifier.fillMaxWidth(),
                        singleLine = true, label = { Text("Search listings") })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            val available = listOf(null) + categories
                            category = available[(available.indexOf(category) + 1) % available.size]
                        }) { Text(category ?: "All categories") }
                        Button(onClick = { runOperation("Marketplace could not be refreshed.") { refreshIndexes() } },
                            enabled = !busy) { Text("Refresh") }
                    }
                    if (snapshot.repositories.isEmpty()) Text("Add a community repository to browse its listings.")
                }
            }
            items(snapshot.repositories, key = { "repo:$it" }) { source ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(indexes[source]?.name ?: source, modifier = Modifier.weight(1f))
                    if (primary) Button(
                        onClick = {
                            runOperation("Could not remove the repository.") {
                                host.registry.setRepository(profile, source, false)
                                indexes.remove(source)
                            }
                        },
                        enabled = !busy
                    ) { Text("Remove repository") }
                }
            }
            val filtered = listings.filter { (_, _, entry) ->
                (category == null || category == entry.category) &&
                    listOf(entry.name, entry.description, entry.author).any { it.contains(search, ignoreCase = true) }
            }
            items(filtered, key = { "listing:${it.first}:${it.third.id}" }) { (_, name, listing) ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(listing.name, style = MaterialTheme.typography.titleLarge)
                    Text("${listing.category} · ${listing.author} · $name")
                    Text(listing.description)
                    if (primary && listing.id !in snapshot.extensions) {
                        Button(onClick = { requestInstall(listing.manifestUrl, listing = listing) }, enabled = !busy) {
                            Text("Review installation")
                        }
                    }
                }
            }
        } else {
            val installed = snapshot.extensions.toSortedMap().values.toList()
            if (installed.isEmpty()) item("empty") { Text("No extensions installed.") }
            items(installed, key = { it.current.manifest.id }) { record ->
                val pkg = record.current
                val manifest = pkg.manifest
                val active = record.grant(profile) != null
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(manifest.name, style = MaterialTheme.typography.titleLarge)
                    Text("${manifest.version} · ${manifest.author} · ${if (active) "Enabled" else "Disabled"}")
                    Text(manifest.description)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (active && !snapshot.safeMode) Button(onClick = { open(manifest.id, manifest.contributes.screens.first().id) }) {
                            Text("Open")
                        }
                        Button(onClick = {
                            if (active) runOperation("Could not disable this extension.") {
                                host.registry.setEnabled(manifest.id, profile, pkg, false)
                            } else action = PendingApproval(pkg, pkg)
                        }, enabled = !busy) { Text(if (active) "Disable and revoke" else "Review and enable") }
                        if (primary && pkg.source.startsWith("https://")) Button(
                            onClick = { requestInstall(pkg.source, pkg) }, enabled = !busy
                        ) { Text("Check for update") }
                    }
                    if (active && !snapshot.safeMode && "library.read" in manifest.permissions &&
                        BuildConfig.IS_DEBUG_BUILD && BuildConfig.DEBUG && primary) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(enabled = !busy, onClick = {
                                runOperation("Stage a valid private media library from ADB first.") {
                                    val token = checkNotNull(host.registry.active(manifest.id, profile))
                                    val review = withContext(Dispatchers.IO) {
                                        val file = context.cacheDir.resolve("media-library.json")
                                        require(file.length() in 1L..MAX_LIBRARY_BYTES.toLong())
                                        val bytes = file.readBytes()
                                        check(file.delete())
                                        val parsed = parseLibrary(bytes)
                                        LibraryReview(token, bytes, "${parsed.items.size} items · " + parsed.origins.joinToString(", "))
                                    }
                                    check(host.canUse(token))
                                    libraryReview = review
                                }
                            }) { Text("Import media library") }
                            Button(enabled = !busy, onClick = {
                                host.registry.active(manifest.id, profile)?.let {
                                    libraryReview = LibraryReview(it, null, "Remove private media and guide from this profile?")
                                }
                            }) { Text("Clear library") }
                        }
                    }
                    if (primary) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        record.previous?.let { previous ->
                            Button(onClick = {
                                runOperation("Rollback failed.") { host.registry.rollback(manifest.id, profile, pkg) }
                            }, enabled = !busy) { Text("Roll back to ${previous.manifest.version}") }
                        }
                        Button(onClick = { uninstall = pkg }, enabled = !busy) { Text("Uninstall") }
                    }
                }
            }
        }
    }

    libraryReview?.let { review ->
        ConfirmExtensionAction(review.token.extension.manifest.name,
            if (review.bytes == null) "Remove" else "Replace library", { libraryReview = null }, {
                libraryReview = null
                runOperation("Could not change the media library.") {
                    check(host.canUse(review.token))
                    host.registry.replaceLibrary(review.token, review.bytes)
                    status = "Library updated. Open the extension to refresh its catalog."
                }
            }) {
            Text(review.summary)
            if (review.bytes != null) Text("Share titles, groups and schedule with this extension and allow native playback from these origins.")
        }
    }
    action?.let { pending ->
        val manifest = pending.pkg.manifest
        val activate = pending.pkg == pending.installed
        ConfirmExtensionAction(
            title = manifest.name,
            approve = if (activate) "Allow and enable" else if (pending.installed == null) "Allow and install" else "Allow and update",
            dismiss = { action = null },
            confirm = {
                action = null
                runOperation("Could not save this extension. Check for an existing installation or changed publisher.") {
                    if (activate) host.registry.setEnabled(manifest.id, profile, pending.pkg, true)
                    else host.registry.install(pending.pkg, profile, pending.installed)
                    url = ""
                }
            }
        ) {
            Text("${manifest.version} · ${manifest.author}")
            Text(pending.pkg.source)
            Text(pending.pkg.publisherFingerprint?.let { "Signature verified · key $it" } ?: "Unsigned publisher")
            Text(if (manifest.permissions.isEmpty()) "No additional permissions requested."
                else "Requested permissions · ${manifest.permissions.joinToString()}")
            manifest.network.allowedOrigins.forEach { Text(it) }
        }
    }
    uninstall?.let { pkg ->
        ConfirmExtensionAction("Uninstall ${pkg.manifest.name}?", "Uninstall", { uninstall = null }, {
            uninstall = null
            runOperation("Could not uninstall this extension.") { host.registry.uninstall(pkg.manifest.id, profile, pkg) }
        }) { Text("This removes the extension and its saved data for all profiles.") }
    }
}

@Composable
private fun ConfirmExtensionAction(
    title: String,
    approve: String,
    dismiss: () -> Unit,
    confirm: () -> Unit,
    content: @Composable () -> Unit
) {
    val cancelFocus = remember { FocusRequester() }
    Dialog(onDismissRequest = dismiss) {
        Surface {
            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                content()
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = dismiss, modifier = Modifier.focusRequester(cancelFocus)) { Text("Cancel") }
                    Button(onClick = confirm) { Text(approve) }
                }
            }
        }
        LaunchedEffect(Unit) { cancelFocus.requestFocus() }
    }
}
