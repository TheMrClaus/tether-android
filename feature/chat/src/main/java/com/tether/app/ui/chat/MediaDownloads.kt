package com.tether.app.ui.chat

import com.tether.app.client.ToolMediaResult
import com.tether.app.client.DeclaredLengthSink
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/*
 * ta-7qtd: picture downloads that outlive the row asking for them. The web's <img> goes on loading when
 * it is scrolled away; a coroutine of the composition does not, so on a slow link a big picture started
 * at byte 0 every time it came back.
 */

/** One picture on its way. */
internal class MediaFlight(val origin: String?) {
    val progress = MutableStateFlow(MediaProgress())
    var waiters = 0 // guarded by MediaFlights

    /** The last load ended with the connection dropping after some of the bytes. */
    @Volatile var cut = false
    lateinit var job: Deferred<MediaImage>
}

/** The app-wide pictures in flight, one per (server, source, decode size). */
internal object MediaFlights {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val flights = HashMap<String, MediaFlight>()

    /**
     * Waits for [key]'s picture, starting [load] only when none is on its way. Cancelling the caller only stops the
     * waiting: a download that has its slot runs to its end. One still queued that nobody waits for is dropped, so
     * rows scrolled past never stand in front of the one on screen.
     */
    suspend fun join(
        origin: String?,
        key: String,
        report: MutableStateFlow<MediaProgress?>?,
        load: suspend (MediaFlight) -> MediaImage,
    ): MediaImage {
        val id = "${origin.orEmpty()} $key"
        val flight = synchronized(flights) {
            (flights[id] ?: MediaFlight(origin).also { made ->
                flights[id] = made
                made.job = scope.async(start = CoroutineStart.LAZY) { load(made) }
                made.job.invokeOnCompletion { forget(id, made) }
            }).also { it.waiters++ }
        }
        try {
            return coroutineScope {
                val forward = report?.let { out -> launch { flight.progress.collect { out.value = it } } }
                try {
                    flight.job.await()
                } finally {
                    forward?.cancel()
                }
            }
        } catch (_: CancellationException) {
            currentCoroutineContext().ensureActive()
            // The flight itself was cancelled (a sign-in change), not this caller.
            return MediaImage.Failed
        } finally {
            synchronized(flights) {
                if (--flight.waiters == 0 && !flight.progress.value.started) {
                    forget(id, flight)
                    flight.job.cancel()
                }
            }
        }
    }

    /**
     * A cut flight about to queue for a slot again: false when nobody waits for it any more (it is not asked again);
     * else it is a queued flight once more, so the last row to leave drops it ([join]) instead of it standing in front
     * of the one on screen.
     */
    fun requeue(flight: MediaFlight): Boolean = synchronized(flights) {
        if (flight.waiters == 0) return false
        flight.progress.value = MediaProgress()
        true
    }

    /** Rows waiting for one of [origin]'s pictures (tests: every row has asked before the answer is let go). */
    internal fun waiting(origin: String?): Int = synchronized(flights) { flights.values.filter { it.origin == origin }.sumOf { it.waiters } }

    private fun forget(id: String, flight: MediaFlight) {
        synchronized(flights) { if (flights[id] === flight) flights.remove(id) }
    }

    /** Cancels every flight of another server than [keep] (an origin key); null: all of them. */
    fun cancelAllBut(keep: String?) {
        val gone = synchronized(flights) {
            flights.entries.filter { keep == null || it.value.origin?.let(ToolMediaCache::originKey) != keep }.map { it.key to it.value }
        }
        gone.forEach { (id, flight) ->
            forget(id, flight)
            flight.job.cancel()
        }
    }
}

/** One flight's bytes: when the last one came, and the download slot it holds until [giveSlot]. */
internal class MediaTransfer(private val flight: MediaFlight, private val release: () -> Unit) {
    private val holds = AtomicBoolean(true)

    /** Moves on with every sign of life; [IdleClock] reads it. */
    @Volatile var beats = 0L
        private set

    /** The bytes are all in: nothing left to stall. */
    @Volatile var done = false
        private set

    fun touch() {
        beats++
    }

    fun giveSlot() {
        if (holds.compareAndSet(true, false)) release()
    }

    fun finished() {
        done = true
        giveSlot()
    }

    /** The app's own file refused a write (a full disk): the sources report it as a failure with no status too. */
    @Volatile var sinkFailed = false
        private set

    fun noteSinkFailed() {
        sinkFailed = true
    }

    /**
     * [result] with no HTTP status after bytes had arrived: the line dropped, the server said nothing. A write the app's
     * own file refused is not a cut: asking again would only fill the disk again.
     */
    fun noteCut(result: ToolMediaResult) {
        flight.cut = result is ToolMediaResult.Failed && result.code == null && flight.progress.value.received > 0 && !sinkFailed
    }

    fun declared(total: Long) {
        touch()
        flight.progress.update { it.copy(total = total) }
    }

    fun received(count: Int) {
        touch()
        flight.progress.update { it.copy(received = it.received + count) }
    }
}

/**
 * How long a download has been silent, counted a watcher tick at a time with each step capped: a process Android froze
 * in the background wakes to one big gap, which is not silence on the line.
 */
internal class IdleClock(private val tickMs: Long, private var lastMs: Long, private var seen: Long) {
    private var idle = 0L

    fun tick(nowMs: Long, beats: Long): Long {
        idle = if (beats != seen) 0L else idle + minOf(nowMs - lastMs, tickMs * 2)
        seen = beats
        lastMs = nowMs
        return idle
    }
}

/** [out] with its bytes counted into [transfer]. */
internal class ProgressSink(private val out: OutputStream, private val transfer: MediaTransfer) : OutputStream(), DeclaredLengthSink {
    override fun declaredLength(bytes: Long) = transfer.declared(bytes)

    override fun write(b: Int) {
        local { out.write(b) }
        transfer.received(1)
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        local { out.write(b, off, len) }
        transfer.received(len)
    }

    private inline fun local(write: () -> Unit) {
        try {
            write()
        } catch (e: IOException) {
            transfer.noteSinkFailed()
            throw e
        }
    }

    override fun flush() = out.flush()

    override fun close() = out.close()
}
