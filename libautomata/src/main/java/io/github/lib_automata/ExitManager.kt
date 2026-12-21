package io.github.lib_automata

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration

/**
 * Manages the termination of running scripts
 */
class ExitManager {
    private val scope = CoroutineScope(Dispatchers.Default)
    private val pauseMutex = Mutex()

    /** Left by [resume] for the script's own thread to run before it carries on. */
    private val beforeContinuing = AtomicReference<(() -> Unit)?>(null)

    fun wait(duration: Duration) {
        checkExitRequested()

        runBlockingOnScope {
            delay(duration)
        }

        // A pause that came during the delay holds the script here, before it works out what to tap or swipe next
        checkExitRequested()
    }

    private fun runBlockingOnScope(block: suspend () -> Unit) = runBlocking {
        try {
            withContext(scope.coroutineContext) {
                block()
            }
        } catch (e: CancellationException) {
            throw ScriptAbortException()
        }
    }

    /**
     * Checks if the stop button has been pressed.
     *
     * @throws ScriptAbortException if the button has been pressed
     */
    fun checkExitRequested() {
        /* Every image search, tap and highlight lands here, so the running-and-not-paused case
           has to skip the dispatch below. Reading both states without locking is enough: this is
           a polling checkpoint, and a stop or pause arriving just after is caught by the next. */
        if (scope.isActive && !pauseMutex.isLocked && beforeContinuing.get() == null) {
            return
        }

        runBlockingOnScope {
            pauseMutex.withLock { }
        }

        beforeContinuing.getAndSet(null)?.invoke()
    }

    fun pause() = runBlocking { pauseMutex.lock() }

    /**
     * @param beforeContinuing runs on the script's own thread before its next step, so nothing it changes is
     * in use at that moment. If the script is paused again before getting to it, it runs after that pause.
     */
    fun resume(beforeContinuing: (() -> Unit)? = null) {
        if (beforeContinuing != null) {
            this.beforeContinuing.set(beforeContinuing)
        }

        pauseMutex.unlock()
    }

    /**
     * Requests exit
     */
    fun exit() = scope.cancel()
}
