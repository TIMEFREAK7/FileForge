package io.github.timefreak7.fileforge.image

import android.app.Service
import android.content.ComponentName
import android.content.ContextWrapper
import android.content.Intent
import android.content.ServiceConnection
import android.os.Binder
import android.os.Bundle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch

class ParserCallsTest {
    /** Connects at once, in this process, and counts unbinds. */
    private class FakeContext : ContextWrapper(null) {
        var unbound = 0
        override fun bindService(intent: Intent, conn: ServiceConnection, flags: Int): Boolean {
            conn.onServiceConnected(ComponentName("test", "test"), Binder())
            return true
        }
        override fun unbindService(conn: ServiceConnection) { unbound++ }
    }

    @Test fun cancellingIsNotAConverterFailure() = runBlocking {
        val context = FakeContext()
        val calls = ParserCalls(context, { "engine" }, { 0 })
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        var thrown: Throwable? = null
        val job = launch(Dispatchers.Default) {
            try {
                calls.call(Service::class.java, 60_000, false) { _, _ ->
                    started.complete(Unit)
                    release.await()
                    Bundle()
                }
            } catch (t: Throwable) {
                thrown = t
                throw t
            }
        }
        started.await()
        job.cancelAndJoin()
        release.countDown()
        assertTrue("expected a cancellation, got $thrown", thrown is CancellationException)
        assertEquals("the parser stays bound for the next call", 0, context.unbound)
    }
}
