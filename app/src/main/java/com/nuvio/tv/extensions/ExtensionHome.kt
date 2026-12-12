package com.nuvio.tv.extensions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

internal data class ExtensionHomeLink(val route: String, val title: String, val publisher: String)
internal const val EXTENSION_HOME_KEY = "nuvio-modular-home-links"

@Composable
internal fun extensionHomeLinks(): List<ExtensionHomeLink> {
    val host = LocalExtensionHost.current ?: return emptyList()
    val state by host.registry.state.collectAsState()
    val profile by host.profiles.activeProfileId.collectAsState()
    return remember(state, profile) {
        if (state.safeMode) emptyList()
        else state.extensions.toSortedMap().values.filter { it.grant(profile) != null }.flatMap { installed ->
            val manifest = installed.current.manifest
            manifest.contributes.home.map { ExtensionHomeLink(extensionRoute(manifest.id, it.screen), it.title, manifest.name) }
        }
    }
}

@Composable
internal fun ExtensionHomeLinks(links: List<ExtensionHomeLink>, focus: FocusRequester, onFocus: () -> Unit = {}) {
    val navigate = LocalExtensionNavigation.current ?: return
    Column(Modifier.padding(horizontal = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("From your extensions", style = MaterialTheme.typography.titleLarge)
        links.forEachIndexed { index, link ->
            val modifier = Modifier.onFocusChanged { if (it.isFocused) onFocus() }
            Button(onClick = { navigate(link.route) }, modifier = if (index == 0) modifier.focusRequester(focus) else modifier) {
                Text("${link.title} · ${link.publisher}")
            }
        }
    }
}
