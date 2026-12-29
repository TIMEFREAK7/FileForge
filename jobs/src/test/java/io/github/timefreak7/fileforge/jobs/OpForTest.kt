package io.github.timefreak7.fileforge.jobs

import io.github.timefreak7.fileforge.core.Format
import io.github.timefreak7.fileforge.core.Format.HEIC
import io.github.timefreak7.fileforge.core.Format.JPG
import io.github.timefreak7.fileforge.core.Format.PDF
import io.github.timefreak7.fileforge.core.Format.PNG
import org.junit.Assert.assertEquals
import org.junit.Test

class OpForTest {
    private fun check(expected: JobOp, target: Format, vararg inputs: Format?) =
        assertEquals("${inputs.toList()} to $target", expected, JobQueue.opFor(inputs.toList(), target))

    @Test fun images() {
        check(JobOp.CONVERT, PNG, JPG)
        check(JobOp.CONVERT, JPG, JPG, PNG, HEIC)
        check(JobOp.COMBINE_PDF, PDF, JPG)
        check(JobOp.COMBINE_PDF, PDF, JPG, PNG)
    }

    @Test fun pdfs() {
        check(JobOp.COMPRESS_PDF, PDF, PDF)
        check(JobOp.COMBINE_PDF, PDF, PDF, PDF)
        check(JobOp.PDF_TO_IMAGES, JPG, PDF)
        check(JobOp.PDF_TO_IMAGES, PNG, PDF, PDF)
    }

    @Test fun mixed() {
        check(JobOp.COMBINE_PDF, PDF, JPG, PDF)
        check(JobOp.PDF_TO_IMAGES, JPG, PNG, PDF)
    }

    /** A file whose type is not known yet is treated as an image; its bytes decide when it is copied in. */
    @Test fun unknownType() {
        check(JobOp.CONVERT, JPG, null)
        check(JobOp.COMBINE_PDF, PDF, null, PDF)
    }
}
