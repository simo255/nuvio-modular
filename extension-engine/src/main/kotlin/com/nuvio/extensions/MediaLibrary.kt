package com.nuvio.extensions

import kotlinx.serialization.Serializable

const val MAX_LIBRARY_BYTES = 8 * 1024 * 1024

@Serializable
data class Program(val title: String, val start: Long, val end: Long)

@Serializable
data class LibraryItem(
    val id: String, val title: String, val group: String, val url: String,
    val format: String, val programs: List<Program> = emptyList()
)

@Serializable
data class LibraryQuery(
    val group: String = "", val text: String = "", val ids: List<String>? = null,
    val offset: Int = 0, val groupOffset: Int = 0
)

@Serializable
data class PublicItem(val id: String, val title: String, val group: String, val programs: List<Program>)

@Serializable
data class LibraryPage(
    val size: Int, val total: Int, val groups: List<String>, val groupCount: Int, val items: List<PublicItem>
)

class MediaLibrary(val items: List<LibraryItem>) {
    val origins = items.map { publicUrl(it.url).origin() }.distinct()
    private val groups = items.map { it.group }.distinct().sorted()

    init {
        require(items.size <= 5000 && origins.size <= 12)
        require(items.distinctBy { it.id }.size == items.size)
        for (item in items) {
            require(contributionId.matches(item.id) && validText(item.title, 64) && validText(item.group, 48))
            require(item.format in setOf("hls", "progressive") && item.programs.size <= 24)
            require(item.programs.all { validText(it.title, 100) && it.start in 0L..4102444800L && it.end > it.start && it.end <= 4102444800L })
        }
    }

    fun select(query: LibraryQuery): List<LibraryItem> {
        require(query.text.length <= 160 && query.group.length <= 48 && query.offset in 0..5000 &&
            query.groupOffset in 0..5000 && (query.ids?.size ?: 0) <= 256)
        val ids = query.ids?.toSet()
        return items.filter {
            (ids == null || it.id in ids) && (query.group.isEmpty() || query.group == it.group) &&
                it.title.contains(query.text, ignoreCase = true)
        }
    }

    fun page(query: LibraryQuery, now: Long): LibraryPage {
        val matches = select(query)
        return LibraryPage(items.size, matches.size, groups.drop(query.groupOffset).take(10), groups.size,
            matches.drop(query.offset).take(8).map { item ->
                PublicItem(item.id, item.title, item.group,
                    item.programs.filter { it.end > now }.sortedBy { it.start }.take(4))
            })
    }
}

fun parseLibrary(bytes: ByteArray): MediaLibrary {
    require(bytes.size in 1..MAX_LIBRARY_BYTES)
    val data = boundedJson(bytes.decodeToString(throwOnInvalidSequence = true), MAX_LIBRARY_BYTES)
    return MediaLibrary(extensionJson.decodeFromString<List<LibraryItem>>(data)).also { require(it.items.isNotEmpty()) }
}
