package com.nuvio.extensions

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class MarketplaceIndex(val indexVersion: Int, val name: String, val extensions: List<MarketplaceEntry>)

@Serializable
data class MarketplaceEntry(
    val id: String,
    val name: String,
    val description: String,
    val category: String,
    val author: String,
    val manifestUrl: String
)

fun parseIndex(bytes: ByteArray): MarketplaceIndex {
    val index = extensionJson.decodeFromString<MarketplaceIndex>(
        boundedJson(bytes.decodeToString(throwOnInvalidSequence = true), 96 * 1024)
    )
    require(index.indexVersion == 1 && validText(index.name, 64) && index.extensions.size <= 80) { "Invalid marketplace index" }
    require(index.extensions.map { it.id }.distinct().size == index.extensions.size) { "Duplicate marketplace IDs" }
    index.extensions.forEach {
        require(validText(it.id, 83) && validText(it.name, 48) && validText(it.description, 480) &&
            validText(it.category, 32) && validText(it.author, 64)) { "Invalid marketplace listing" }
        manifestUrl(it.manifestUrl)
    }
    return index
}

// Reject deeply nested input before deserialization can construct a tree.
fun boundedJson(text: String, limit: Int): String {
    require(text.length <= limit) { "Message exceeds the size limit" }
    var depth = 0
    var quoted = false
    var escaped = false
    for (character in text) {
        if (quoted) {
            when {
                escaped -> escaped = false
                character == '\\' -> escaped = true
                character == '"' -> quoted = false
            }
        } else when (character) {
            '"' -> quoted = true
            '{', '[' -> require(++depth <= 32) { "Message nesting limit exceeded" }
            '}', ']' -> require(--depth >= 0) { "Invalid message" }
        }
    }
    require(depth == 0 && !quoted) { "Incomplete message" }
    return text
}

@Serializable
data class ScreenNode(
    val type: String,
    val id: String? = null,
    val text: String? = null,
    val value: String? = null,
    val action: ScreenAction? = null,
    val children: List<ScreenNode> = emptyList()
)

@Serializable data class ScreenAction(val type: String, val target: String)
@Serializable data class ActionResult(val navigate: String? = null)

fun validateScreen(root: ScreenNode, allowedScreens: Set<String>): ScreenNode {
    require(root.type == "screen") { "Expected a screen root" }
    val keys = mutableSetOf<String>()
    var nodes = 0
    fun visit(node: ScreenNode, depth: Int) {
        require(++nodes <= 180 && depth <= 7) { "Extension screen is too large" }
        node.id?.let { require(contributionId.matches(it) && keys.add(it)) { "Invalid or duplicate component ID" } }
        require(node.children.size <= 100 && (node.text == null || validText(node.text, 500)) &&
            (node.value == null || node.value.length <= 160)) { "Invalid component content" }
        when (node.type) {
            "screen" -> require(depth == 0 && node.action == null)
            "column", "row", "list", "grid" -> require(node.action == null)
            "heading", "text", "empty", "error" -> require(node.text != null && node.children.isEmpty() && node.action == null)
            "loading" -> require(node.children.isEmpty() && node.action == null)
            "button", "card", "input", "toggle" -> {
                require(node.id != null && node.text != null && node.action != null && node.children.isEmpty())
                val action = node.action
                require(when (action.type) {
                    "event" -> contributionId.matches(action.target)
                    "navigate" -> node.type in setOf("button", "card") && action.target in allowedScreens
                    else -> false
                }) { "Invalid component action" }
                if (node.type == "toggle") require(node.value in setOf("true", "false"))
            }
            else -> error("Unknown component type")
        }
        node.children.forEach { visit(it, depth + 1) }
    }
    visit(root, 0)
    return root
}

@Serializable
data class RuntimeReply(
    val state: String,
    val sequence: Int? = null,
    val method: String? = null,
    val argument: JsonElement? = null,
    val result: JsonElement? = null,
    val error: String? = null
)
