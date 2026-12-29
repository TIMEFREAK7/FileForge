package io.github.timefreak7.fileforge.jobs

import io.github.timefreak7.fileforge.core.Format
import io.github.timefreak7.fileforge.core.PageSize
import io.github.timefreak7.fileforge.core.Preset
import io.github.timefreak7.fileforge.pdf.PageRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class JobStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val store by lazy { JobStore(folder.root) }

    /** No field at its default, so one that is not saved shows up. */
    private fun full(id: String, op: JobOp) = JobRecord(
        id = id,
        createdAt = 1_798_000_000_000,
        target = Format.PDF,
        preset = Preset(quality = 61, maxSide = 1234, keepMetadata = true, outputName = "नमस्ते \"a\" / b", dpi = 201, pageSize = PageSize.entries.first { it != PageSize.A4 }),
        inputs = listOf(
            JobInput("scan.pdf", Format.PDF, done = true, pagesDone = 7, note = "already small"),
            JobInput("locked.pdf", Format.PDF, error = "protected", needsPassword = true),
            JobInput("unknown.bin", null, error = "This is not a PDF."),
        ),
        op = op,
        outputs = listOf(JobOutput("content://x/1", "scan_p001.jpg", Format.JPG), JobOutput("content://x/2", "scan.pdf", Format.PDF)),
        pages = listOf(PageRef(0, 4, 90), PageRef(1, 0)),
        splits = listOf(listOf(PageRef(0, 0)), listOf(PageRef(0, 1, 270), PageRef(1, 2))),
        removePassword = true,
    )

    private fun simple(id: String, createdAt: Long) = JobRecord(id, createdAt, Format.JPG, Preset(), listOf(JobInput("a.png", Format.PNG)))

    @Test fun everyJobTypeReadsBackTheSame() {
        for (op in JobOp.entries) {
            val job = full("job-$op", op)
            store.save(job)
            assertEquals(job, store.load(job.id))
        }
        assertEquals(JobOp.entries.size, store.all().size)
    }

    @Test fun phaseOneRecordStillLoads() {
        File(store.dir("old").apply { mkdirs() }, "job.json").writeText(
            """{"id":"old","createdAt":5,"target":"JPG","quality":90,"maxSide":0,"keepMetadata":false,"inputs":[
                {"name":"a.heic","format":"HEIC","outputUri":"content://x/1","outputNameDone":"a.jpg"},
                {"name":"b.heic","format":"HEIC","error":"damaged"}]}""",
        )
        val job = store.load("old")!!
        assertEquals(JobOp.CONVERT, job.op)
        assertEquals(listOf(JobOutput("content://x/1", "a.jpg", Format.JPG)), job.outputs)
        assertEquals(listOf(true, false), job.inputs.map { it.done })
        assertEquals("damaged", job.inputs[1].error)
        assertEquals(PageSize.A4, job.preset.pageSize)
    }

    @Test fun damagedRecordDoesNotHideTheOthers() {
        store.save(simple("older", 1))
        store.save(simple("newer", 2))
        File(store.dir("cut").apply { mkdirs() }, "job.json").writeText("""{"id":"cut","crea""")
        store.dir("empty").mkdirs()
        assertNull(store.load("cut"))
        assertEquals("newest first", listOf("newer", "older"), store.all().map { it.id })
    }

    @Test fun pruneKeepsWhatItShould() {
        val day = 24L * 60 * 60 * 1000
        val now = 100 * day
        for ((id, age) in listOf("fresh" to 6L, "week" to 8L, "month" to 31L, "running" to 31L)) {
            store.save(simple(id, now - age * day))
            store.inputDir(id).mkdirs()
            store.inputFile(id, 0).writeText("x")
        }
        store.prune(now) { it == "running" }
        assertEquals(setOf("fresh", "week", "running"), store.all().map { it.id }.toSet())
        assertTrue("kept for Retry", store.inputFile("fresh", 0).exists())
        assertFalse("copies go after 7 days", store.inputFile("week", 0).exists())
        assertFalse("history goes after 30", store.dir("month").exists())
        assertTrue("a running job is never touched", store.inputFile("running", 0).exists())
    }
}
