package io.github.timefreak7.fileforge.core

import org.junit.Assert.assertEquals
import org.junit.Test

class PageOrderTest {
    /** Pages are letters; the capitals are selected. */
    private fun move(pages: String, earlier: Boolean) =
        pages.toMutableList().also { PageOrder.move(it, earlier, Char::isUpperCase) }.joinToString("")

    private fun split(pages: String) = PageOrder.splitBefore(pages.toList(), Char::isUpperCase).map { it.joinToString("") }

    @Test fun onePageMovesOneStep() {
        assertEquals("aCbd", move("abCd", earlier = true))
        assertEquals("abdC", move("abCd", earlier = false))
    }

    @Test fun neighboursStayTogether() {
        assertEquals("BCad", move("aBCd", earlier = true))
        assertEquals("adBC", move("aBCd", earlier = false))
    }

    @Test fun pagesWithGapsEachMoveOneStep() {
        assertEquals("BaDce", move("aBcDe", earlier = true))
        assertEquals("acBeD", move("aBcDe", earlier = false))
    }

    @Test fun pagesAtTheEndStayPut() {
        assertEquals("ABcd", move("ABcd", earlier = true))
        assertEquals("abCD", move("abCD", earlier = false))
        assertEquals("the rest still move", "ACb", move("AbC", earlier = true))
    }

    @Test fun nothingOrEverythingSelectedChangesNothing() {
        for (pages in listOf("", "a", "A", "abc", "ABC")) for (earlier in listOf(true, false)) assertEquals(pages, move(pages, earlier))
    }

    @Test fun splitStartsAFileAtEachSelectedPage() {
        assertEquals(listOf("ab", "Cd", "E"), split("abCdE"))
        assertEquals("selecting the first page adds nothing", listOf("Ab", "C"), split("AbC"))
        assertEquals(listOf("A", "B", "C"), split("ABC"))
    }

    @Test fun noSplitWithoutASelection() {
        assertEquals(listOf("abc"), split("abc"))
        assertEquals(emptyList<String>(), split(""))
    }
}
