package maruf61.appsearch.search

import java.util.Locale

/**
 * Scores how well a query matches an app. Pure Kotlin so it can be unit tested on the JVM.
 * A score of 0 means "no match"; higher is better. Tiers are far apart on purpose so that
 * usage ranking only reorders apps inside the same tier.
 */
object Matcher {

    const val EXACT = 1000
    const val PREFIX = 900
    const val ALIAS_EXACT = 880
    const val ALIAS_PREFIX = 850
    const val WORD_PREFIX = 800
    const val COMPACT_PREFIX = 780
    const val INITIALS = 700
    const val CONTAINS = 600
    const val ALIAS_CONTAINS = 580
    const val PACKAGE_SEGMENT = 500
    const val PACKAGE_CONTAINS = 450
    const val TYPO = 350
    const val FUZZY_MAX = 300
    const val FUZZY_MIN = 210

    /** Precomputed, folded view of one app. Build once per app, reuse for every keystroke. */
    class Doc(label: String, packageName: String) {
        val words: List<String> = Normalizer.words(label)
        val folded: String = Normalizer.foldQuery(label)
        val compact: String = words.joinToString("")
        val initials: String = words.joinToString("") { it.substring(0, 1) }
        val pkg: String = packageName.lowercase(Locale.ROOT)
        val pkgSegments: List<String> = pkg.split('.')
    }

    /**
     * @param query already folded with [Normalizer.foldQuery]
     * @param aliases already folded user aliases for this app
     */
    fun score(
        query: String,
        doc: Doc,
        aliases: List<String> = emptyList(),
        matchPackage: Boolean = true,
        fuzzy: Boolean = true,
    ): Int {
        if (query.isEmpty()) return 0
        val q = query
        val qCompact = if (q.indexOf(' ') >= 0) q.replace(" ", "") else q
        var best = 0

        if (doc.folded == q || doc.compact == qCompact) return EXACT
        if (doc.folded.startsWith(q)) best = PREFIX

        for (a in aliases) {
            val s = when {
                a == q -> ALIAS_EXACT
                a.startsWith(q) -> ALIAS_PREFIX
                q.length >= 2 && a.contains(q) -> ALIAS_CONTAINS
                else -> 0
            }
            if (s > best) best = s
        }
        if (best >= ALIAS_PREFIX) return best

        if (best < WORD_PREFIX) {
            for (i in 1 until doc.words.size) {
                if (doc.words[i].startsWith(q)) { best = WORD_PREFIX; break }
            }
        }
        if (best < COMPACT_PREFIX && doc.compact.startsWith(qCompact)) best = COMPACT_PREFIX
        if (best < INITIALS && qCompact.length >= 2 && doc.words.size >= 2 && doc.initials.startsWith(qCompact)) {
            best = INITIALS
        }
        if (best < CONTAINS && q.length >= 2 && (doc.folded.contains(q) || doc.compact.contains(qCompact))) {
            best = CONTAINS
        }
        if (best >= CONTAINS) return best

        if (matchPackage && qCompact.length >= 3) {
            for (seg in doc.pkgSegments) {
                if (seg.startsWith(qCompact)) { best = maxOf(best, PACKAGE_SEGMENT); break }
            }
            if (best < PACKAGE_CONTAINS && doc.pkg.contains(qCompact)) best = PACKAGE_CONTAINS
        }
        if (best > 0) return best

        if (fuzzy) {
            if (qCompact.length >= 4 && isTypoOfPrefix(qCompact, doc)) return TYPO
            if (qCompact.length >= 3) {
                val f = subsequenceScore(qCompact, doc)
                if (f > 0) return f
            }
        }
        return 0
    }

    /** One typo (insert, delete, substitute, swap) away from the start of the label or of a word. */
    private fun isTypoOfPrefix(q: String, doc: Doc): Boolean {
        if (nearPrefix(q, doc.compact)) return true
        for (i in 1 until doc.words.size) if (nearPrefix(q, doc.words[i])) return true
        return false
    }

    private fun nearPrefix(q: String, target: String): Boolean {
        if (target.isEmpty() || target[0] != q[0]) return false
        for (len in (q.length - 1)..(q.length + 1)) {
            if (len < 1 || len > target.length) continue
            if (editDistance(q, target.substring(0, len), 1) <= 1) return true
        }
        return false
    }

    /** Optimal string alignment distance, cut off once it exceeds [limit]. */
    fun editDistance(a: String, b: String, limit: Int): Int {
        val n = a.length
        val m = b.length
        if (kotlin.math.abs(n - m) > limit) return limit + 1
        var prev2 = IntArray(m + 1)
        var prev = IntArray(m + 1) { it }
        var cur = IntArray(m + 1)
        for (i in 1..n) {
            cur[0] = i
            var rowMin = cur[0]
            for (j in 1..m) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var v = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    v = minOf(v, prev2[j - 2] + 1)
                }
                cur[j] = v
                if (v < rowMin) rowMin = v
            }
            if (rowMin > limit) return limit + 1
            val t = prev2; prev2 = prev; prev = cur; cur = t
        }
        return prev[m]
    }

    /**
     * Letters of the query appear in order inside the label, starting at the beginning of a word.
     * Tighter matches score higher; very spread-out matches are rejected.
     */
    private fun subsequenceScore(q: String, doc: Doc): Int {
        val t = doc.compact
        if (t.length < q.length) return 0
        var bestSpan = Int.MAX_VALUE
        var wordStart = 0
        for (w in doc.words) {
            val start = wordStart
            wordStart += w.length
            if (t[start] != q[0]) continue
            var ti = start
            var qi = 0
            while (ti < t.length && qi < q.length) {
                if (t[ti] == q[qi]) qi++
                ti++
            }
            if (qi == q.length) {
                val span = ti - start
                if (span < bestSpan) bestSpan = span
            }
        }
        if (bestSpan == Int.MAX_VALUE) return 0
        val gaps = bestSpan - q.length
        if (gaps > q.length + 2) return 0
        return maxOf(FUZZY_MIN, FUZZY_MAX - gaps * 10)
    }
}
