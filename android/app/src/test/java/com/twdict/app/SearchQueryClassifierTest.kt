package com.twdict.app

import com.twdict.app.core.db.QueryKind
import com.twdict.app.core.db.SearchQueryClassifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchQueryClassifierTest {

    @Test
    fun classifiesAllFourQueryModes() {
        assertEquals(QueryKind.HANZI, SearchQueryClassifier.classify("垃圾"))
        assertEquals(QueryKind.ZHUYIN, SearchQueryClassifier.classify("ㄌㄜˋ ㄙㄜˋ"))
        assertEquals(QueryKind.NUMBERED_PINYIN, SearchQueryClassifier.classify("dian4nao3"))
        assertEquals(QueryKind.NUMBERED_PINYIN, SearchQueryClassifier.classify("le4 se4"))
        assertEquals(QueryKind.LATIN, SearchQueryClassifier.classify("lese"))
        assertEquals(QueryKind.LATIN, SearchQueryClassifier.classify("bubble tea"))
    }

    @Test
    fun buildsSafeFts5QueriesWithoutInjection() {
        val hanziQ = SearchQueryClassifier.buildSearchQuery("電腦", limit = 20)
        assertTrue(hanziQ.sql.contains("entries_fts MATCH ?"))
        assertEquals(20, hanziQ.args.last())

        val zhuyinQ = SearchQueryClassifier.buildSearchQuery("ㄌㄜˋ ㄙㄜˋ")
        assertTrue(zhuyinQ.sql.contains("zhuyin"))

        val numQ = SearchQueryClassifier.buildSearchQuery("lv4 se4")
        assertEquals("lv4se4", numQ.args[0])

        val escaped = SearchQueryClassifier.escapeFtsToken("hello \"world\"")
        assertEquals("hello \"\"world\"\"", escaped)
    }
}
