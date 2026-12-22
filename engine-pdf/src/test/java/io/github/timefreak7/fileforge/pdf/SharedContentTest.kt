package io.github.timefreak7.fileforge.pdf

import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.cos.COSString
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedContentTest {
    private fun dict(vararg entries: Pair<String, COSBase>) =
        COSDictionary().apply { entries.forEach { (k, v) -> setItem(COSName.getPDFName(k), v) } }

    private fun page(resources: COSDictionary) = dict("Contents" to COSStream(), "Resources" to resources)

    private fun leaks(hidden: COSDictionary, kept: COSDictionary) = SharedContent.isIn(kept, SharedContent.of(listOf(hidden)))

    @Test fun sharedResourcesCarryTheHiddenPagesImage() {
        val shared = dict("XObject" to dict("Im1" to COSStream(), "Im2" to COSStream()))
        assertTrue(leaks(page(shared), page(shared)))
    }

    @Test fun separateDictionariesCanPointAtTheSameImage() {
        val image = COSStream()
        assertTrue(leaks(page(dict("XObject" to dict("Im1" to image))), page(dict("XObject" to dict("X" to image)))))
    }

    @Test fun contentNestedInAFormCounts() {
        val image = COSStream()
        val form = COSStream().apply { setItem(COSName.RESOURCES, dict("XObject" to dict("Im1" to image))) }
        assertTrue(leaks(page(dict("XObject" to dict("Fm1" to form))), page(dict("XObject" to dict("Im1" to image)))))
    }

    @Test fun sharedLabelsCount() {
        val properties = dict("P1" to dict("ActualText" to COSString("secret")))
        assertTrue(leaks(page(dict("Properties" to properties)), page(dict("Properties" to properties))))
    }

    @Test fun type3FontsAreDrawings() {
        val font = dict("Type" to COSName.FONT, "Subtype" to COSName.getPDFName("Type3"), "CharProcs" to dict("a" to COSStream()))
        assertTrue(leaks(page(dict("Font" to dict("F1" to font))), page(dict("Font" to dict("F1" to font)))))
    }

    @Test fun sharedFontsAndColourSpacesAreFine() {
        val font = dict("Type" to COSName.FONT, "Subtype" to COSName.getPDFName("TrueType"), "ToUnicode" to COSStream())
        val shared = dict("Font" to dict("F1" to font), "ColorSpace" to dict("CS0" to COSStream()))
        assertFalse(leaks(page(shared), page(shared)))
    }

    @Test fun pagesWithTheirOwnContentAreFine() =
        assertFalse(leaks(page(dict("XObject" to dict("Im1" to COSStream()))), page(dict("XObject" to dict("Im1" to COSStream())))))
}
