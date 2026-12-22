package io.github.timefreak7.fileforge.pdf

import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSObject
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.cos.COSString
import java.util.Collections
import java.util.IdentityHashMap

/**
 * S13: finds what a kept page shares with a hidden one. Many PDFs, scans above all, give every page the same
 * resources dictionary, so copying a kept page would copy the hidden page's images with it.
 */
internal object SharedContent {
    private val COLOUR_SPACES = setOf(COSName.COLORSPACE, COSName.getPDFName("CS"))
    private val TYPE3 = COSName.getPDFName("Type3")

    /**
     * Every stream and string reachable from [pages]: their drawing, images, forms, patterns and labels.
     * Ordinary fonts and colour spaces are left out: nearly every page shares them and they hold no page
     * content (a font's subset does show which letters the document uses). Type 3 fonts are drawings, so they count.
     */
    fun of(pages: List<COSDictionary>): Set<COSBase> =
        reach(pages, skipFontsAndColours = true).filterTo(identitySet()) { it is COSStream || it is COSString }

    /** Whether anything in [hidden] would be written out with [page]. */
    fun isIn(page: COSDictionary, hidden: Set<COSBase>): Boolean = reach(listOf(page), skipFontsAndColours = false).any { it in hidden }

    private fun reach(roots: List<COSBase>, skipFontsAndColours: Boolean): Set<COSBase> {
        val seen = identitySet()
        val todo = ArrayDeque(roots)
        while (todo.isNotEmpty()) {
            val next = todo.removeLast()
            val o = (if (next is COSObject) next.`object` else next) ?: continue
            if (!seen.add(o)) continue
            when (o) {
                is COSDictionary -> {
                    if (skipFontsAndColours && o.getCOSName(COSName.TYPE) == COSName.FONT && o.getCOSName(COSName.SUBTYPE) != TYPE3) continue
                    for ((key, value) in o.entrySet()) {
                        if (value != null && !(skipFontsAndColours && key in COLOUR_SPACES)) todo += value
                    }
                }
                is COSArray -> for (value in o) if (value != null) todo += value
            }
        }
        return seen
    }

    /** By identity: two equal strings in different places are not the same object. */
    private fun identitySet(): MutableSet<COSBase> = Collections.newSetFromMap(IdentityHashMap())
}
