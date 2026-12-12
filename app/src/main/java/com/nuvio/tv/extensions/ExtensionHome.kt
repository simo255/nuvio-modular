package com.nuvio.tv.extensions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
internal fun extensionHomeLinks(search: String? = null): List<ExtensionHomeLink> {
    val host = LocalExtensionHost.current ?: return emptyList()
    val state by host.registry.state.collectAsState()
    val profile by host.profiles.activeProfileId.collectAsState()
    return remember(state, profile, search) {
        if (state.safeMode || search?.isBlank() == true) emptyList()
        else state.extensions.toSortedMap().values.filter { it.grant(profile) != null }.flatMap { installed ->
            val manifest = installed.current.manifest
            val dynamic = installed.catalogs[profile].orEmpty().filter {
                if (search == null) it.home else it.title.contains(search, ignoreCase = true)
            }.map { ExtensionHomeLink(extensionRoute(manifest.id, it.screen), it.title, manifest.name) }
            if (search != null) dynamic else (dynamic + manifest.contributes.home.map {
                ExtensionHomeLink(extensionRoute(manifest.id, it.screen), it.title, manifest.name)
            }).distinctBy { it.route }
        }
    }
}

@Composable
internal fun ExtensionHomeLinks(links: List<ExtensionHomeLink>, focus: FocusRequester, onFocus: () -> Unit = {}) {
    val navigate = LocalExtensionNavigation.current ?: return
    Column(Modifier.padding(horizontal = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("From your extensions", style = MaterialTheme.typography.titleLarge)
        LazyRow(Modifier.focusRequester(focus), contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(links, key = { it.route }) { link ->
                val modifier = Modifier.widthIn(max = 320.dp).onFocusChanged { if (it.isFocused) onFocus() }
                Button(onClick = { navigate(link.route) }, modifier = modifier) {
                    Text("${link.title} · ${link.publisher}", maxLines = 3)
                }
            }
        }
    }
}
