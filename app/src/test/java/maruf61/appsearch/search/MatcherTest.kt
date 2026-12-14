package maruf61.appsearch.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MatcherTest {

    private fun score(query: String, label: String, pkg: String = "com.example.app", aliases: List<String> = emptyList()) =
        Matcher.score(Normalizer.foldQuery(query), Matcher.Doc(label, pkg), aliases.map { Normalizer.foldQuery(it) })

    @Test fun foldsTurkishLetters() {
        assertEquals("isbank", Normalizer.fold("İşbank"))
        assertEquals("isik", Normalizer.fold("IŞIK"))
        assertEquals("isik", Normalizer.fold("ışık"))
        assertEquals("cagri gunes oz", Normalizer.fold("Çağrı Güneş Öz"))
    }

    @Test fun turkishQueryFindsLabelEitherWay() {
        assertEquals(Matcher.PREFIX, score("isb", "İşbank"))
        assertEquals(Matcher.PREFIX, score("İŞB", "isbank"))
        assertEquals(Matcher.PREFIX, score("zir", "Ziraat Mobil"))
    }

    @Test fun splitsCamelCaseAndSeparators() {
        assertEquals(listOf("whats", "app"), Normalizer.words("WhatsApp"))
        assertEquals(listOf("mi", "home"), Normalizer.words("Mi Home"))
        assertEquals(listOf("app", "search"), Normalizer.words("App Search+"))
    }

    @Test fun tiersAreOrdered() {
        assertEquals(Matcher.EXACT, score("maps", "Maps"))
        assertEquals(Matcher.PREFIX, score("goo", "Google Maps"))
        assertEquals(Matcher.WORD_PREFIX, score("map", "Google Maps"))
        assertEquals(Matcher.INITIALS, score("gm", "Google Maps"))
        assertEquals(Matcher.INITIALS, score("wa", "WhatsApp"))
        assertEquals(Matcher.CONTAINS, score("oogl", "Google Maps"))
        assertEquals(Matcher.COMPACT_PREFIX, score("googlem", "Google Maps"))
    }

    @Test fun singleLetterOnlyMatchesStarts() {
        assertEquals(Matcher.PREFIX, score("g", "Google"))
        assertEquals(0, score("o", "Google"))
    }

    @Test fun packageNameMatches() {
        assertEquals(Matcher.PACKAGE_SEGMENT, score("vakif", "VK Mobil", "com.vakifkatilim.mobil"))
        assertEquals(Matcher.PACKAGE_CONTAINS, score("katilim", "VK Mobil", "com.vakifkatilim.mobil"))
        assertEquals(0, Matcher.score("vakif", Matcher.Doc("VK Mobil", "com.vakifkatilim.mobil"), matchPackage = false))
    }

    @Test fun aliasesMatch() {
        assertEquals(Matcher.ALIAS_EXACT, score("banka", "Ziraat Mobil", aliases = listOf("banka")))
        assertEquals(Matcher.ALIAS_PREFIX, score("ban", "Ziraat Mobil", aliases = listOf("banka")))
        assertEquals(0, score("kargo", "Ziraat Mobil", aliases = listOf("banka")))
    }

    @Test fun toleratesOneTypo() {
        assertEquals(Matcher.TYPO, score("whtas", "WhatsApp"))
        assertEquals(Matcher.TYPO, score("telegarm", "Telegram"))
        assertEquals(Matcher.TYPO, score("spotfy", "Spotify"))
    }

    @Test fun fuzzySubsequenceIsBoundedAndWeakest() {
        val s = score("ytb", "YouTube")
        assertTrue("expected a fuzzy score, got $s", s in Matcher.FUZZY_MIN..Matcher.FUZZY_MAX)
        assertEquals(0, score("xyz", "YouTube"))
        assertEquals(0, Matcher.score("ytb", Matcher.Doc("YouTube", "a.b"), fuzzy = false))
    }

    @Test fun editDistanceBasics() {
        assertEquals(0, Matcher.editDistance("abc", "abc", 1))
        assertEquals(1, Matcher.editDistance("abc", "acb", 1))
        assertEquals(1, Matcher.editDistance("abc", "ab", 1))
        assertTrue(Matcher.editDistance("abc", "xyz", 1) > 1)
    }
}
