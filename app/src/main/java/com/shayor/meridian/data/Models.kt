package com.shayor.meridian.data

import androidx.compose.runtime.Immutable

enum class Topic(val label: String) {
    World("World"), Bangladesh("Bangladesh"), Business("Business"), Tech("Technology"), Science("Science"),
    Health("Health"), Culture("Culture"), Sport("Sport"),

    /** Stories whose subject is unknown. They appear in Today and in search, but have no page of their own. */
    General("News");

    companion object {
        val pages = entries - General
        fun of(name: String?) = entries.find { it.name == name } ?: General
    }
}

enum class Lang(val label: String, val code: String) {
    English("English", "en"), Bangla("বাংলা", "bn");

    companion object {
        fun of(code: String?) = entries.find { it.code == code } ?: English
    }
}

/** One story from one outlet. [wire] marks stories that arrived over the live wire instead of a feed. */
@Immutable
data class Story(
    val url: String,
    val title: String,
    val summary: String,
    val image: String?,
    val source: String,
    val topic: Topic,
    val time: Long,
    val author: String?,
    val lang: Lang,
    val wire: Boolean = false,
    val breaking: Boolean = false,
    val saved: Boolean = false,
    val read: Boolean = false,
    /** Address of the stream, if the story is a video. */
    val video: String? = null,
) {
    val id: Long = hash(url)

    companion object {
        /** 64-bit FNV-1a: stable between runs, and collisions are not a practical concern for a few thousand links. */
        fun hash(text: String): Long {
            var h = -0x340d631b7bdddcdbL
            for (c in text) h = (h xor c.code.toLong()) * 0x100000001b3L
            return h
        }
    }
}

/** The same event as told by one or more outlets. [lead] is the version shown on cards. */
@Immutable
data class Cluster(val lead: Story, val stories: List<Story>) {
    val key: Long get() = lead.id
    val sources: List<String> = stories.map { it.source }.distinct()
    val breaking: Boolean = stories.any { it.breaking }
    val newest: Long = stories.maxOf { it.time }
    val oldest: Long = stories.minOf { it.time }
}

/** Everything the main screens draw, worked out away from the main thread and published in one piece. */
@Immutable
data class Edition(
    val stories: List<Story> = emptyList(),
    val clusters: List<Cluster> = emptyList(),
    val briefing: List<Cluster> = emptyList(),
    val breaking: List<Cluster> = emptyList(),
    val topics: Map<Topic, List<Cluster>> = emptyMap(),
    val wire: List<Story> = emptyList(),
    val videos: List<Story> = emptyList(),
    val made: Long = 0,
) {
    private val byId = stories.associateBy { it.id }
    private val clusterOf = HashMap<Long, Cluster>().apply { clusters.forEach { c -> c.stories.forEach { put(it.id, c) } } }

    fun story(id: Long) = byId[id]
    fun cluster(id: Long) = clusterOf[id]
}
