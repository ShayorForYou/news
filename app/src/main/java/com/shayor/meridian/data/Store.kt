package com.shayor.meridian.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Keeps stories on the phone, so the app opens with yesterday's news instead of an empty screen when offline. */
class Store(context: Context) : SQLiteOpenHelper(context, "meridian.db", null, 2) {
    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE stories(url TEXT PRIMARY KEY, id INTEGER NOT NULL, title TEXT NOT NULL, summary TEXT NOT NULL, image TEXT, source TEXT NOT NULL, " +
                "topic TEXT NOT NULL, time INTEGER NOT NULL, author TEXT, lang TEXT NOT NULL, wire INTEGER NOT NULL, breaking INTEGER NOT NULL, " +
                "saved INTEGER NOT NULL DEFAULT 0, read INTEGER NOT NULL DEFAULT 0, video TEXT)",
        )
        db.execSQL("CREATE INDEX stories_id ON stories(id)")
        db.execSQL("CREATE INDEX stories_time ON stories(time)")
        db.execSQL("CREATE TABLE bodies(url TEXT PRIMARY KEY, blocks TEXT NOT NULL)")
        db.execSQL("CREATE TABLE sent(title TEXT NOT NULL, time INTEGER NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) db.execSQL("ALTER TABLE stories ADD COLUMN video TEXT")
    }

    /** Adds new stories and refreshes known ones, leaving their time and the reader's marks alone. Returns the new ones. */
    fun merge(stories: List<Story>): List<Story> {
        if (stories.isEmpty()) return emptyList()
        val fresh = ArrayList<Story>()
        val db = writableDatabase
        db.beginTransactionNonExclusive()
        try {
            for (story in stories) {
                val row = ContentValues().apply {
                    put("url", story.url); put("id", story.id); put("title", story.title); put("summary", story.summary); put("image", story.image)
                    put("source", story.source); put("topic", story.topic.name); put("time", story.time); put("author", story.author)
                    put("lang", story.lang.code); put("wire", story.wire.int); put("breaking", story.breaking.int); put("video", story.video)
                }
                if (db.insertWithOnConflict("stories", null, row, SQLiteDatabase.CONFLICT_IGNORE) >= 0) fresh += story
                else db.update("stories", ContentValues().apply {
                    put("title", story.title); put("summary", story.summary)
                    if (story.image != null) put("image", story.image)
                    if (story.video != null) put("video", story.video)
                }, "url = ?", arrayOf(story.url))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return fresh
    }

    fun since(time: Long): List<Story> = query("time > ? ORDER BY time DESC LIMIT 2600", "$time")
    fun saved(): List<Story> = query("saved > 0 ORDER BY saved DESC")
    fun history(): List<Story> = query("read > 0 ORDER BY read DESC LIMIT 200")
    fun byId(id: Long): Story? = query("id = ?", "$id").firstOrNull()

    fun search(text: String): List<Story> {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.take(6)
        if (words.isEmpty()) return emptyList()
        val args = words.flatMap { word ->
            val like = "%" + word.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
            listOf(like, like)
        }
        return query(words.joinToString(" AND ") { "(title LIKE ? ESCAPE '\\' OR summary LIKE ? ESCAPE '\\')" } + " ORDER BY time DESC LIMIT 120", *args.toTypedArray())
    }

    fun setSaved(url: String, at: Long) = mark(url, "saved", at)
    fun setRead(url: String, at: Long) = mark(url, "read", at)

    private fun mark(url: String, column: String, at: Long) {
        writableDatabase.update("stories", ContentValues().apply { put(column, at) }, "url = ?", arrayOf(url))
    }

    fun clearHistory() {
        writableDatabase.update("stories", ContentValues().apply { put("read", 0) }, null, null)
    }

    fun body(url: String): String? = readableDatabase.rawQuery("SELECT blocks FROM bodies WHERE url = ?", arrayOf(url)).use { if (it.moveToFirst()) it.getString(0) else null }

    fun keepBody(url: String, blocks: String) {
        writableDatabase.insertWithOnConflict("bodies", null, ContentValues().apply { put("url", url); put("blocks", blocks) }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun sentSince(time: Long): List<String> = readableDatabase.rawQuery("SELECT title FROM sent WHERE time > ?", arrayOf("$time")).use { rows ->
        buildList { while (rows.moveToNext()) add(rows.getString(0)) }
    }

    fun remember(title: String, time: Long) {
        writableDatabase.insert("sent", null, ContentValues().apply { put("title", title); put("time", time) })
    }

    /** Old stories go, unless the reader saved or read them. */
    fun prune(now: Long) {
        val db = writableDatabase
        db.delete("stories", "time < ? AND saved = 0 AND read < ?", arrayOf("${now - 5 * DAY}", "${now - 30 * DAY}"))
        db.delete("bodies", "url NOT IN (SELECT url FROM stories)", null)
        db.delete("sent", "time < ?", arrayOf("${now - 3 * DAY}"))
    }

    private fun query(where: String, vararg args: String): List<Story> =
        readableDatabase.rawQuery("SELECT url, title, summary, image, source, topic, time, author, lang, wire, breaking, saved, read, video FROM stories WHERE $where", args).use { rows ->
            ArrayList<Story>(rows.count).apply { while (rows.moveToNext()) add(story(rows)) }
        }

    private fun story(row: Cursor) = Story(
        url = row.getString(0), title = row.getString(1), summary = row.getString(2), image = row.getString(3), source = row.getString(4),
        topic = Topic.of(row.getString(5)), time = row.getLong(6), author = row.getString(7), lang = Lang.of(row.getString(8)),
        wire = row.getInt(9) != 0, breaking = row.getInt(10) != 0, saved = row.getLong(11) > 0, read = row.getLong(12) > 0, video = row.getString(13),
    )

    private val Boolean.int get() = if (this) 1 else 0
}
