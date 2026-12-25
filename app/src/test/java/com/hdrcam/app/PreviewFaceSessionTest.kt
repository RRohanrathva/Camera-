package com.hdrcam.app

import com.hdrcam.app.camera.PreviewFaceSession
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Test

class PreviewFaceSessionTest {
    @Test fun releaseGraphInitializerFailureDisablesOnlyTheOptionalDetector() {
        var attempts = 0
        val errors = mutableListOf<Throwable>()
        val session = PreviewFaceSession<AutoCloseable>(
            create = {
                attempts++
                throw ExceptionInInitializerError(IllegalStateException("no caller found on the stack for: E2.d"))
            },
            onFailure = { errors.add(it) },
            onReady = { fail("Uninitialized model reported ready") }
        )
        repeat(30) { assertTrue(session.detect { listOf(1) }.isEmpty()) }
        session.close()
        assertEquals(1, attempts)
        assertTrue(errors.single() is ExceptionInInitializerError)
    }

    @Test fun successfulModelIsReusedAndReleasedOnce() {
        var ready = 0
        var created = 0
        var closed = 0
        val s = PreviewFaceSession({ created++; AutoCloseable { closed++ } },{ fail(it.message) },{ ready++ })
        repeat(4) { assertEquals(listOf(it), s.detect { _ -> listOf(it) }) }
        s.close()
        s.close()
        assertEquals(1,created)
        assertEquals(1,ready)
        assertEquals(1,closed)
    }

    @Test fun bothNativeAndJavaFailuresCanFallBackEvenWhenCloseFails() {
        for (error in listOf(NoClassDefFoundError(),UnsatisfiedLinkError(),IllegalStateException())) {
            var count = 0
            val s = PreviewFaceSession({ AutoCloseable { throw UnsatisfiedLinkError() } },{ count++ },{})
            assertTrue(s.detect<Int> { throw error }.isEmpty())
            assertTrue(s.detect { listOf(1) }.isEmpty())
            s.close()
            assertEquals(2,count)
        }
    }

    @Test fun cancellationAndFatalErrorsPropagate() {
        val s = PreviewFaceSession({ AutoCloseable {} },{ fail(it.message) },{})
        assertThrows(CancellationException::class.java) { s.detect<Int> { throw CancellationException() } }
        assertThrows(OutOfMemoryError::class.java) { s.detect<Int> { throw OutOfMemoryError() } }
        s.close()
    }
}
