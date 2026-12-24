package com.shayor.meridian.data

import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Recognises when several outlets report the same event. Headlines and summaries become weighted word lists in which rare
 * words count for more, and stories whose lists are close enough are put together.
 */
object Clusters {
    private const val WINDOW = 36 * HOUR
    private const val NEAR = 0.34f
    private const val NEAR_SAME_SOURCE = 0.42f

    private val split = Regex("""[^\p{L}\p{M}\p{N}]+""")
    private val common = (
        "the a an and or but of in on at to for from by with as is are was were be been has have had it its this that these those he she they his her their " +
            "you your we our i not no new says say said after over more than how why what who when where will would could can may about into out up down amid " +
            "against off all just now first last one two year years day days week month today live update updates news video watch latest report reports " +
            "us uk former set make made get gets back people world some other most here there been being during while before between under " +
            "ও এবং এর এই যে কি না করে করা হয় হয়ে থেকে জন্য সঙ্গে নিয়ে তার তাঁর এক করতে হবে হচ্ছে বলে বলেন পর আজ কী যা"
        ).split(' ').toHashSet()

    fun words(text: String): List<String> = text.lowercase().replace("’s", "").replace("'s", "").split(split)
        .filter { (it.length > 2 || it.length == 2 && it[0].isDigit()) && it !in common }
        .map { if (it.length > 4 && it.endsWith('s') && !it.endsWith("ss")) it.dropLast(1) else it }

    private class Vector(val story: Story, val weights: Map<String, Float>)

    fun build(stories: List<Story>): List<Cluster> {
        if (stories.isEmpty()) return emptyList()
        val counted = stories.map { story ->
            val counts = HashMap<String, Float>()
            words(story.title).forEach { counts[it] = 1f }
            words(Text.shorten(story.summary, 200)).forEach { counts.putIfAbsent(it, 0.35f) }
            counts
        }
        val seen = HashMap<String, Int>()
        counted.forEach { it.keys.forEach { word -> seen.merge(word, 1, Int::plus) } }
        val total = stories.size.toFloat()
        val vectors = stories.mapIndexed { i, story ->
            val weights = counted[i].mapValuesTo(HashMap()) { (word, weight) -> weight * ln(1f + total / seen.getValue(word)) }
            val length = sqrt(weights.values.sumOf { (it * it).toDouble() }).toFloat().coerceAtLeast(1e-6f)
            weights.entries.forEach { it.setValue(it.value / length) }
            Vector(story, weights)
        }.sortedByDescending { it.story.time }

        // Comparing every pair would be slow. Only groups that share a fairly rare word are worth a look.
        val groups = ArrayList<MutableList<Vector>>()
        val index = HashMap<String, MutableList<Int>>()
        for (vector in vectors) {
            var best = -1
            var bestScore = 0f
            val candidates = HashSet<Int>()
            for (word in vector.weights.keys) if (seen.getValue(word) < 60) index[word]?.let(candidates::addAll)
            for (candidate in candidates) {
                val group = groups[candidate]
                val first = group[0]
                if (first.story.lang != vector.story.lang || first.story.time - vector.story.time > WINDOW) continue
                val toFirst = similarity(first, vector)
                if (toFirst < NEAR * 0.55f) continue // stops one group from swallowing another through a chain of neighbours
                var score = toFirst
                var same = first.story.source == vector.story.source
                for (i in 1 until group.size) {
                    score = maxOf(score, similarity(group[i], vector))
                    same = same || group[i].story.source == vector.story.source
                }
                if (score > bestScore && score >= if (same) NEAR_SAME_SOURCE else NEAR) {
                    best = candidate
                    bestScore = score
                }
            }
            if (best < 0) {
                best = groups.size
                groups += ArrayList<Vector>(2)
            }
            groups[best] += vector
            for (word in vector.weights.keys) index.getOrPut(word) { ArrayList(2) }.let { if (best !in it) it += best }
        }
        return groups.map { group -> cluster(group.map { it.story }) }
    }

    private fun similarity(a: Vector, b: Vector): Float {
        val (small, large) = if (a.weights.size < b.weights.size) a.weights to b.weights else b.weights to a.weights
        var sum = 0f
        for ((word, weight) in small) large[word]?.let { sum += weight * it }
        return sum
    }

    private fun cluster(stories: List<Story>): Cluster {
        val newest = stories.maxOf { it.time }
        val lead = stories.maxBy { story ->
            val picture = if (story.image != null) 3f else 0f
            val words = if (story.summary.length > 60) 1f else 0f
            val feed = if (story.wire) 0f else 1f
            // A video page has nothing to read, so it only leads when there is nothing else.
            val video = if (story.video != null || "/video" in story.url || story.title.startsWith("WATCH")) 5f else 0f
            picture + words + feed - video - (newest - story.time) / (6f * HOUR)
        }
        return Cluster(lead, listOf(lead) + stories.filter { it !== lead })
    }

    /** Coverage by many outlets counts most, then freshness, then what the reader follows. */
    fun score(cluster: Cluster, now: Long, followed: Set<Topic>): Double {
        val coverage = 1 + 2.4 * ln(cluster.sources.size.toDouble())
        val age = (now - cluster.newest).coerceAtLeast(0) / HOUR.toDouble()
        val fresh = 0.5.pow(age / 9)
        val interest = if (cluster.lead.topic in followed) 1.3 else 0.9
        val picture = if (cluster.lead.image != null) 1.15 else 0.8
        return coverage * fresh * interest * picture * if (cluster.breaking) 1.6 else 1.0
    }

    /** Marked as breaking by an outlet, or picked up by many outlets within a short time. */
    fun isUrgent(cluster: Cluster, now: Long) =
        cluster.breaking && now - cluster.newest < 3 * HOUR || cluster.sources.size >= 4 && now - cluster.oldest < 4 * HOUR

    fun briefing(clusters: List<Cluster>, now: Long, followed: Set<Topic>, size: Int = 7): List<Cluster> {
        val perTopic = HashMap<Topic, Int>()
        val perSource = HashMap<String, Int>()
        val picked = ArrayList<Cluster>()
        val ranked = clusters.filter { now - it.newest < 24 * HOUR && it.lead.video == null }.map { it to score(it, now, followed) }.sortedByDescending { it.second }
        for ((cluster, _) in ranked) {
            if (picked.size == size) break
            if ((perTopic[cluster.lead.topic] ?: 0) >= 2 || (perSource[cluster.lead.source] ?: 0) >= 2) continue
            perTopic.merge(cluster.lead.topic, 1, Int::plus)
            perSource.merge(cluster.lead.source, 1, Int::plus)
            picked += cluster
        }
        return picked
    }

    /** Whether two headlines are about the same thing, for telling if an alert would repeat an earlier one. */
    fun alike(a: String, b: String): Boolean {
        val first = words(a).toSet()
        val second = words(b).toSet()
        if (first.isEmpty() || second.isEmpty()) return a == b
        val shared = first.count { it in second }
        return shared >= 2 && shared >= 0.4 * minOf(first.size, second.size)
    }
}

const val MINUTE = 60_000L
const val HOUR = 60 * MINUTE
const val DAY = 24 * HOUR
