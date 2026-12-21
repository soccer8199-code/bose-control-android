package com.bosecontrol.bmap.transport

import com.bosecontrol.bmap.protocol.AudioSettings
import com.bosecontrol.bmap.protocol.EqBand
import com.bosecontrol.bmap.protocol.EqSettings
import com.bosecontrol.bmap.protocol.HeadphoneMode
import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicReference

/**
 * Computes minimal diff-only BMAP writes so unchanged AudioSettings or EQ bands
 * never waste Bluetooth round-trips.
 */
object DiffWritePlanner {

    fun shouldWriteAudioSettings(
        confirmed: AudioSettings?,
        target: AudioSettings,
        forceWrite: Boolean = false
    ): Boolean {
        if (forceWrite || confirmed == null) return true
        val safeTarget = target.clamped().copy(autoCnc = false)
        val safeConfirmed = confirmed.clamped().copy(autoCnc = false)
        return safeConfirmed != safeTarget
    }

    /**
     * Returns only the [EqBand] entries whose value differs from [confirmed].
     * When [confirmed] is null (unknown headphone state) or [forceWrite] is true, returns all 3 bands.
     */
    fun planEqBandsToWrite(
        confirmed: EqSettings?,
        target: EqSettings,
        forceWrite: Boolean = false
    ): List<Pair<EqBand, Int>> {
        val t = target.clamped()
        if (forceWrite || confirmed == null) {
            return listOf(
                EqBand.BASS to t.bass,
                EqBand.MID to t.mid,
                EqBand.TREBLE to t.treble
            )
        }
        val c = confirmed.clamped()
        val diff = ArrayList<Pair<EqBand, Int>>(3)
        if (c.bass != t.bass) diff.add(EqBand.BASS to t.bass)
        if (c.mid != t.mid) diff.add(EqBand.MID to t.mid)
        if (c.treble != t.treble) diff.add(EqBand.TREBLE to t.treble)
        return diff
    }

    fun shouldWriteModeHint(
        confirmedMode: HeadphoneMode?,
        targetHint: HeadphoneMode
    ): Boolean {
        if (targetHint != HeadphoneMode.QUIET && targetHint != HeadphoneMode.AWARE) return false
        return confirmedMode != targetHint
    }
}

/**
 * Latest-Wins coroutine coalescer:
 * Rapid consecutive submissions cancel the previous pending/in-flight job so only the
 * most recent command executes — eliminating command queue backlog on fast drags or taps.
 */
class LatestWinsCoalescer<T>(
    private val scope: CoroutineScope
) {
    private val currentJob = AtomicReference<Job?>(null)

    fun submit(
        value: T,
        debounceMs: Long = 0L,
        action: suspend (T) -> Unit
    ): Job {
        val newJob = scope.launch(start = CoroutineStart.LAZY) {
            if (debounceMs > 0L) {
                delay(debounceMs)
            }
            action(value)
        }
        val previous = currentJob.getAndSet(newJob)
        previous?.cancel()
        newJob.start()
        return newJob
    }

    fun cancelPending() {
        currentJob.getAndSet(null)?.cancel()
    }
}
