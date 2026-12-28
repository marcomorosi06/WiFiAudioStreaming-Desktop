/*
 * Copyright (c) 2026 Marco Morosi
 *
 * Licensed under the EUPL, Version 1.2 or - as soon they will be approved by
 * the European Commission - subsequent versions of the EUPL (the "Licence");
 * You may not use this work except in compliance with the Licence.
 * You may obtain a copy of the Licence at:
 *
 * https://joinup.ec.europa.eu/software/page/eupl
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the Licence is distributed on an "AS IS" basis,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the Licence for the specific language governing permissions and
 * limitations under the Licence.
 */

import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Slow work asked for by the window, done on one thread of its own.
 *
 * [submit] only leaves the value and returns, so the window never waits for a
 * disk, a credential store, a child process or a scan of the network adapters.
 * The values are worked on one at a time, in the order they came; a value still
 * waiting when a newer one comes is skipped, because only the last one counts
 * (a slider moved across its range is not a hundred saves).
 *
 * [flush] waits until everything left before the call is done: the program
 * calls it before it ends, so that the last change is never lost.
 */
class LatestWriter<T : Any>(private val name: String, private val work: (T) -> Unit) {

    private val lock = ReentrantLock()
    private val changed = lock.newCondition()
    private var pending: T? = null
    private var submitted = 0L
    private var done = 0L
    private var thread: Thread? = null

    /** Leave [value] to the worker and return at once. */
    fun submit(value: T) {
        lock.withLock {
            pending = value
            submitted++
            // A daemon: it never keeps the program open, [flush] does what is needed.
            if (thread == null) thread = Thread(::run, name).apply { isDaemon = true; start() }
            changed.signalAll()
        }
    }

    /**
     * Wait until every value submitted before this call was worked on or
     * replaced by a newer one that was. False if [timeoutMs] passed first.
     * Returns at once on the worker itself, which would wait for its own end.
     */
    fun flush(timeoutMs: Long = Long.MAX_VALUE): Boolean = lock.withLock {
        if (Thread.currentThread() === thread) return true
        val upTo = submitted
        var left = if (timeoutMs == Long.MAX_VALUE) Long.MAX_VALUE else TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        while (done < upTo) {
            if (left <= 0L) return false
            left = changed.awaitNanos(left)
        }
        true
    }

    private fun run() {
        while (true) {
            var ticket = 0L
            val value = lock.withLock {
                while (pending == null) changed.awaitUninterruptibly()
                ticket = submitted
                pending!!.also { pending = null }
            }
            // One failure must not stop the ones after it.
            runCatching { work(value) }
                .onFailure { AppDebug.log("[$name] ${it.javaClass.simpleName}: ${it.message}") }
            lock.withLock {
                done = ticket
                changed.signalAll()
            }
        }
    }
}
