package com.nuvio.tv.extensions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.extensions.ActionResult
import com.nuvio.extensions.ScreenAction
import com.nuvio.extensions.ScreenNode
import com.nuvio.extensions.extensionJson
import com.nuvio.extensions.validateScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement

@Composable
internal fun ExtensionScreen(id: String, screen: String, open: (String) -> Unit, back: () -> Unit) {
    val host = LocalExtensionHost.current ?: return
    val snapshot by host.registry.state.collectAsState()
    val profile by host.profiles.activeProfileId.collectAsState()
    val context = LocalContext.current
    val pkg = snapshot.extensions[id]
    val access = host.registry.active(id, profile)
    val allowed = pkg?.current?.manifest?.contributes?.screens.orEmpty().map { it.id }.toSet()
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    var generation by remember { mutableIntStateOf(0) }
    var session by remember(access, screen, generation) { mutableStateOf<ExtensionSession?>(null) }
    var tree by remember(access, screen, generation) { mutableStateOf<ScreenNode?>(null) }
    var error by remember(access, screen, generation) { mutableStateOf<String?>(null) }
    var message by remember(access, screen, generation) { mutableStateOf<String?>(null) }
    var media by remember(access, screen, generation) { mutableStateOf<ExtensionMedia?>(null) }
    var busy by remember(access, screen, generation) { mutableStateOf(false) }

    suspend fun render(active: ExtensionSession): ScreenNode = validateScreen(
        extensionJson.decodeFromJsonElement(active.dispatch("render", screen)), allowed
    )

    LaunchedEffect(id) {
        try {
            host.registry.initialize()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            error = "The extension registry could not be read."
        }
    }

    LaunchedEffect(access, screen, generation) {
        if (access == null || screen !in allowed) return@LaunchedEffect
        var runtime: ExtensionSession? = null
        try {
            runtime = ExtensionSession(
                ScriptSandboxFactory.open(context), access, host.registry, host.network,
                authorized = { host.canUse(access) },
                onMedia = { media = it },
                onMessage = { message = it }
            )
            runtime.start(context)
            tree = render(runtime)
            session = runtime
            awaitCancellation()
        } catch (_: TimeoutCancellationException) {
            error = "The extension exceeded its execution time limit."
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            error = "The extension or its sandbox could not display this screen."
        } finally {
            runtime?.close()
        }
    }

    val playable = media
    if (playable != null && access != null) {
        ExtensionPlayer(host, access, playable) { media = null }
        return
    }

    val action: (ScreenAction, String?) -> Unit = execute@{ command, value ->
        val runtime = session ?: return@execute
        if (busy || access == null || !host.canUse(access)) return@execute
        if (command.type == "navigate" && command.target in allowed) {
            open(command.target)
            return@execute
        }
        busy = true
        scope.launch {
            try {
                val next = extensionJson.decodeFromJsonElement<ActionResult>(
                    runtime.dispatch("event", command.target, value?.let(::JsonPrimitive) ?: JsonNull)
                )
                if (next.navigate in allowed && media == null) open(checkNotNull(next.navigate))
                else tree = render(runtime)
            } catch (_: TimeoutCancellationException) {
                runtime.close()
                session = null
                error = "The extension exceeded its execution time limit."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                runtime.close()
                session = null
                error = "The extension could not complete this action."
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(media == null) { if (media == null) focus.requestFocus() }
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 36.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item("extension-host") {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Button(onClick = back, modifier = Modifier.focusRequester(focus)) { Text("Back") }
                Text(pkg?.current?.manifest?.let { "${it.name} · ${it.author}" } ?: "Extension",
                    style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 10.dp))
            }
        }
        if (error != null || access == null || screen !in allowed) {
            item("extension-error") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(error ?: "This extension is unavailable for the active profile.")
                    if (access != null) Button(onClick = { generation++ }) { Text("Retry") }
                }
            }
        } else if (tree == null) {
            item("extension-loading") { Text("Loading…") }
        } else {
            message?.let { notification -> item("extension-message") { Text(notification) } }
            val nodes = tree?.children.orEmpty().flatMap { if (it.type == "list") it.children else listOf(it) }
            items(nodes.size, key = { index -> nodes[index].id?.let { "id:$it" } ?: "position:$index" }) { index ->
                NativeExtensionNode(nodes[index], busy, action)
            }
        }
    }
}

@Composable
private fun NativeExtensionNode(node: ScreenNode, busy: Boolean, onAction: (ScreenAction, String?) -> Unit) {
    val text = node.text.orEmpty()
    when (node.type) {
        "heading" -> Text(text, style = MaterialTheme.typography.headlineSmall)
        "text", "empty", "error" -> Text(text)
        "loading" -> Text(node.text ?: "Loading…")
        "button", "card", "toggle" -> {
            val action = checkNotNull(node.action)
            val toggle = node.type == "toggle"
            val enabled = node.value == "true"
            Button(onClick = { onAction(action, if (toggle) (!enabled).toString() else null) }, enabled = !busy) {
                Text(if (toggle) "$text · ${if (enabled) "On" else "Off"}" else text)
            }
        }
        "input" -> {
            var value by rememberSaveable(node.id, node.value) { mutableStateOf(node.value.orEmpty()) }
            val keyboard = LocalSoftwareKeyboardController.current
            val focus = LocalFocusManager.current
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value, { value = it.take(160) }, label = { Text(text) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        keyboard?.hide()
                        onAction(checkNotNull(node.action), value)
                    }),
                    modifier = Modifier.weight(1f).onPreviewKeyEvent {
                        val native = it.nativeKeyEvent
                        val direction = when (native.keyCode) {
                            android.view.KeyEvent.KEYCODE_DPAD_UP -> FocusDirection.Up
                            android.view.KeyEvent.KEYCODE_DPAD_DOWN -> FocusDirection.Down
                            else -> null
                        }
                        if (direction == null || native.action != android.view.KeyEvent.ACTION_DOWN) false
                        else { keyboard?.hide(); focus.moveFocus(direction) }
                    })
                Button(onClick = { onAction(checkNotNull(node.action), value) }, enabled = !busy) { Text("Apply") }
            }
        }
        "row" -> LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(node.children) { child ->
                Box(Modifier.widthIn(max = 640.dp)) { NativeExtensionNode(child, busy, onAction) }
            }
        }
        "grid" -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            node.children.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { child -> key(child.id) { NativeExtensionNode(child, busy, onAction) } }
                }
            }
        }
        "column", "list" -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            node.children.forEach { child -> key(child.id) { NativeExtensionNode(child, busy, onAction) } }
        }
    }
}
