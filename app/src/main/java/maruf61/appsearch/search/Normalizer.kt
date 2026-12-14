package maruf61.appsearch.search

import java.text.Normalizer as JNormalizer
import java.util.Locale

/**
 * Text folding for search. Everything is reduced to lowercase ASCII-ish letters so that
 * "İşbank", "Isbank" and "isbank" all compare equal, independent of the device locale.
 */
object Normalizer {

    /** Lowercases, strips accents and maps Turkish dotted/dotless i to plain "i". */
    fun fold(input: String): String {
        if (input.isEmpty()) return input
        val decomposed = JNormalizer.normalize(input, JNormalizer.Form.NFKD)
        val sb = StringBuilder(decomposed.length)
        for (ch in decomposed) {
            when (ch) {
                'ı', 'İ' -> sb.append('i')          // ı, İ
                'ß' -> sb.append("ss")                   // ß
                'æ', 'Æ' -> sb.append("ae")         // æ
                'œ', 'Œ' -> sb.append("oe")         // œ
                'ø', 'Ø' -> sb.append('o')          // ø
                'đ', 'Đ' -> sb.append('d')          // đ
                'ł', 'Ł' -> sb.append('l')          // ł
                else -> {
                    val type = Character.getType(ch)
                    val isMark = type == Character.NON_SPACING_MARK.toInt() ||
                        type == Character.ENCLOSING_MARK.toInt() ||
                        type == Character.COMBINING_SPACING_MARK.toInt()
                    if (!isMark) sb.append(ch)
                }
            }
        }
        return sb.toString().lowercase(Locale.ROOT)
    }

    /** Folds a user query: folded, trimmed, inner whitespace collapsed to single spaces. */
    fun foldQuery(input: String): String =
        fold(input).trim().replace(WHITESPACE, " ")

    /**
     * Splits a label into folded words. Breaks on anything that is not a letter or digit
     * and on camelCase boundaries, so "WhatsApp" gives [whats, app] and "Mi Home" gives [mi, home].
     */
    fun words(label: String): List<String> {
        val out = ArrayList<String>(4)
        val cur = StringBuilder()
        var prev = ' '
        fun flush() {
            if (cur.isNotEmpty()) {
                val w = fold(cur.toString())
                if (w.isNotEmpty()) out.add(w)
                cur.setLength(0)
            }
        }
        for (ch in label) {
            if (!Character.isLetterOrDigit(ch)) {
                flush()
            } else {
                if (cur.isNotEmpty() && Character.isUpperCase(ch) && Character.isLowerCase(prev)) flush()
                cur.append(ch)
            }
            prev = ch
        }
        flush()
        return out
    }

    private val WHITESPACE = Regex("\\s+")
}
