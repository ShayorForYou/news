package com.shayor.meridian.data

import org.json.JSONObject

/** A line of the release notes. */
data class Note(val text: String, val kind: Kind) {
    enum class Kind { Heading, Point, Text }
}

/** A version of the app that can be downloaded. [digest] is the SHA-256 of the file, when the server gives one. */
data class Release(val version: String, val notes: List<Note>, val url: String, val size: Long, val digest: String?)

object Releases {
    /** What GitHub says about the latest release, or null when it has no app to download. */
    fun read(json: String): Release? {
        val release = JSONObject(json)
        val assets = release.optJSONArray("assets") ?: return null
        val app = (0 until assets.length()).map { assets.getJSONObject(it) }.firstOrNull { it.optString("name").endsWith(".apk") } ?: return null
        val version = release.getString("tag_name").removePrefix("v")
        if (!version.matches(SAFE)) return null // it becomes part of a file name
        return Release(
            version, notes(if (release.isNull("body")) "" else release.optString("body")), app.getString("browser_download_url"), app.optLong("size"),
            app.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")?.lowercase(),
        )
    }

    /** Whether version [a] comes after [b]. 1.10 is newer than 1.9, and 1.1.0 is newer than 1.1.0-beta1. */
    fun newer(a: String, b: String): Boolean {
        fun numbers(v: String) = v.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val left = numbers(a)
        val right = numbers(b)
        for (i in 0 until maxOf(left.size, right.size)) {
            val by = (left.getOrNull(i) ?: 0).compareTo(right.getOrNull(i) ?: 0)
            if (by != 0) return by > 0
        }
        return '-' !in a && '-' in b
    }

    /** The notes as plain lines. They are written in Markdown, of which only headings and lists mean something here. */
    fun notes(markdown: String): List<Note> {
        val notes = ArrayList<Note>()
        var open = false // whether the next line belongs to the paragraph or point before it
        for (raw in markdown.lines()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("<!--") || "Full Changelog" in line) {
                open = false
                continue
            }
            val text = plain(line.replace(MARK, ""))
            when {
                text.isEmpty() -> open = false
                line.startsWith("#") -> { notes += Note(text, Note.Kind.Heading); open = false }
                POINT.containsMatchIn(line) -> { notes += Note(text, Note.Kind.Point); open = true }
                open -> notes[notes.lastIndex] = notes.last().let { it.copy(text = it.text + " " + text) }
                else -> { notes += Note(text, Note.Kind.Text); open = true }
            }
        }
        return notes
    }

    private fun plain(line: String) = line.replace(LINK, "$1").replace("**", "").replace("__", "").replace("`", "").trim()

    private val SAFE = Regex("[0-9][0-9A-Za-z.-]*")
    private val POINT = Regex("^([-*+]|\\d+[.)])\\s")
    private val MARK = Regex("^(#+|[-*+]|\\d+[.)])\\s+")
    private val LINK = Regex("!?\\[([^]]*)]\\([^)]*\\)")
}
