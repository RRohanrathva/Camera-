package com.hdrcam.app.camera

import java.util.concurrent.CancellationException

/**
 * A broken optional model must not cancel the viewfinder. A failed JVM class initializer
 * raises LinkageError, then NoClassDefFoundError if retried in the same process.
 * Stop retrying on every frame and keep the normal Camera2 AF and metering path alive.
 */
internal class PreviewFaceSession<M : AutoCloseable>(
    private val create: () -> M,
    private val onFailure: (Throwable) -> Unit,
    private val onReady: () -> Unit
) : AutoCloseable {
    private var detector: M? = null
    private var stopped = false

    fun <T> detect(analyze: (M) -> List<T>): List<T> {
        if (stopped) return emptyList()
        val first = detector == null
        val result = try {
            val model = detector ?: create().also { detector = it }
            analyze(model)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: LinkageError) {
            return disable(failure)
        } catch (failure: Exception) {
            return disable(failure)
        }
        if (first) onReady()
        return result
    }

    private fun <T> disable(failure: Throwable): List<T> {
        onFailure(failure)
        close()
        return emptyList()
    }

    override fun close() {
        stopped = true
        val previous = detector ?: return
        detector = null
        try {
            previous.close()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: LinkageError) {
            onFailure(failure)
        } catch (failure: Exception) {
            onFailure(failure)
        }
    }
}
