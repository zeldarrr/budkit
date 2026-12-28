package me.kavishdevar.librepods.simulation

import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Delay
import kotlinx.coroutines.DisposableHandle
import kotlinx.coroutines.InternalCoroutinesApi
import java.util.PriorityQueue
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.resume
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds

/**
 * Real threads, because the app blocks some of them, but a clock that only moves when a test says so. A test goes on once
 * nothing happens anymore: everything that runs has ended, waits for the clock, or waits for the AirPods.
 */
@OptIn(InternalCoroutinesApi::class)
class SimulatedTime : CoroutineDispatcher(), Delay {
    private class Timer(val at: Duration, val number: Long, val action: () -> Unit)

    private val lock = ReentrantLock()
    private val changed = lock.newCondition()
    private val timers = PriorityQueue<Timer>(compareBy<Timer> { it.at }.thenBy { it.number })
    private var timerCount = 0L
    private var busy = 0

    /** What nothing caught. Android closes the app then. */
    val crashes = CopyOnWriteArrayList<Throwable>()

    private val threads = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "simulated").apply {
            isDaemon = true
            setUncaughtExceptionHandler { _, e -> crashes += e }
        }
    }

    /** Since the phone started, like the clock of Android. */
    @Volatile
    var now: Duration = 1.hours
        private set

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        lock.withLock { busy++ }
        threads.execute {
            try {
                block.run()
            } catch (e: Throwable) {
                crashes += e
            } finally {
                lock.withLock {
                    busy--
                    changed.signalAll()
                }
            }
        }
    }

    /** Runs [block] on another thread, until it ends or waits for something. */
    fun start(block: () -> Unit) {
        dispatch(EmptyCoroutineContext, Runnable(block))
        settle()
    }

    fun schedule(after: Duration, action: () -> Unit): DisposableHandle {
        val timer = lock.withLock { Timer(now + after.coerceAtLeast(Duration.ZERO), timerCount++, action).also { timers += it } }
        return DisposableHandle { lock.withLock { timers -= timer } }
    }

    override fun scheduleResumeAfterDelay(timeMillis: Long, continuation: CancellableContinuation<Unit>) {
        val handle = schedule(timeMillis.milliseconds) { continuation.resume(Unit) }
        continuation.invokeOnCancellation { handle.dispose() }
    }

    override fun invokeOnTimeout(timeMillis: Long, block: Runnable, context: CoroutineContext): DisposableHandle =
        schedule(timeMillis.milliseconds) { block.run() }

    /** Until nothing happens anymore. */
    fun settle() = lock.withLock {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
        while (busy > 0) {
            if (changed.awaitNanos(deadline - System.nanoTime()) <= 0 && busy > 0) {
                val stacks = Thread.getAllStackTraces().filterKeys { it.name == "simulated" }.values.joinToString("\n\n") { it.joinToString("\n") }
                throw TimeoutException("$busy still busy:\n$stacks")
            }
        }
    }

    /** For something that happens while the thread that calls this, which is one of the app, is between two instructions. */
    fun whileSettling(block: () -> Unit) {
        lock.withLock { busy-- }
        block()
        settle()
        lock.withLock { busy++ }
    }

    fun advance(by: Duration) {
        val end = now + by
        settle()
        while (true) {
            val timer = lock.withLock { timers.peek()?.takeIf { it.at <= end }?.also { timers.poll() } } ?: break
            now = maxOf(now, timer.at)
            timer.action()
            settle()
        }
        now = end
    }

    /** What code of the app that blocks waits for. Only one thread can wait for it. */
    inner class Inbox<T : Any> {
        private val items = ArrayDeque<T>()
        private var isAwaited = false

        fun put(item: T) = lock.withLock {
            items += item
            if (isAwaited) {
                // here and not once the other thread wakes up, or a test could go on before that
                isAwaited = false
                busy++
            }
            changed.signalAll()
        }

        fun take(): T = lock.withLock {
            if (items.isEmpty()) {
                check(busy > 0 && !isAwaited) { "this would block forever" }
                isAwaited = true
                busy--
                changed.signalAll()
                while (items.isEmpty()) changed.await()
            }
            items.removeFirst()
        }
    }

    fun stop() {
        threads.shutdownNow()
    }
}
