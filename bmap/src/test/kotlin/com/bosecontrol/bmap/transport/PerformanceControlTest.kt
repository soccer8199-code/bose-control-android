package com.bosecontrol.bmap.transport

import com.bosecontrol.bmap.protocol.AudioSettings
import com.bosecontrol.bmap.protocol.EqBand
import com.bosecontrol.bmap.protocol.EqSettings
import com.bosecontrol.bmap.protocol.HeadphoneMode
import com.bosecontrol.bmap.protocol.SpatialMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PerformanceControlTest {

    @Test
    fun diffWritePlannerSkipsIdenticalAudioSettingsAndEqBands() {
        val currentAudio = AudioSettings(cncLevel = 6, autoCnc = false, spatial = SpatialMode.OFF, windBlock = true)
        assertFalse(DiffWritePlanner.shouldWriteAudioSettings(currentAudio, currentAudio))
        // Even if autoCnc differs (forced to 0 on safe writes), identical safe settings skip write
        assertFalse(DiffWritePlanner.shouldWriteAudioSettings(currentAudio, currentAudio.copy(autoCnc = true)))
        assertTrue(DiffWritePlanner.shouldWriteAudioSettings(currentAudio, currentAudio.copy(cncLevel = 8)))
        assertTrue(DiffWritePlanner.shouldWriteAudioSettings(null, currentAudio))
        assertTrue(DiffWritePlanner.shouldWriteAudioSettings(currentAudio, currentAudio, forceWrite = true))

        val currentEq = EqSettings(bass = -2, mid = 0, treble = 1)
        // Identical EQ -> 0 packets
        assertTrue(DiffWritePlanner.planEqBandsToWrite(currentEq, EqSettings(-2, 0, 1)).isEmpty())
        // Single changed band -> 1 packet only
        assertEquals(
            listOf(EqBand.MID to 2),
            DiffWritePlanner.planEqBandsToWrite(currentEq, EqSettings(-2, 2, 1))
        )
        // Two changed bands -> 2 packets only
        assertEquals(
            listOf(EqBand.BASS to 1, EqBand.TREBLE to 0),
            DiffWritePlanner.planEqBandsToWrite(currentEq, EqSettings(1, 0, 0))
        )
        // Unknown confirmed EQ -> all 3 bands
        assertEquals(3, DiffWritePlanner.planEqBandsToWrite(null, currentEq).size)
    }

    @Test
    fun diffWritePlannerModeHintOnlyWritesQuietOrAwareWhenChanged() {
        assertFalse(DiffWritePlanner.shouldWriteModeHint(HeadphoneMode.QUIET, HeadphoneMode.QUIET))
        assertTrue(DiffWritePlanner.shouldWriteModeHint(HeadphoneMode.CUSTOM, HeadphoneMode.QUIET))
        assertTrue(DiffWritePlanner.shouldWriteModeHint(null, HeadphoneMode.AWARE))
        assertFalse(DiffWritePlanner.shouldWriteModeHint(HeadphoneMode.QUIET, HeadphoneMode.CUSTOM))
    }

    @Test
    fun latestWinsCoalescerCancelsSupersededSubmissionsAndRunsOnlyLatest() = runTest {
        val coalescer = LatestWinsCoalescer<Int>(this)
        val executed = mutableListOf<Int>()

        coalescer.submit(1, debounceMs = 100L) { executed.add(it) }
        coalescer.submit(2, debounceMs = 100L) { executed.add(it) }
        coalescer.submit(3, debounceMs = 100L) { executed.add(it) }
        coalescer.submit(10, debounceMs = 100L) { executed.add(it) }

        advanceUntilIdle()
        assertEquals(listOf(10), executed)
    }

    @Test
    fun latestWinsCoalescerCancelsInFlightCommandWhenNewerArrives() = runTest {
        val coalescer = LatestWinsCoalescer<String>(this)
        val completed = mutableListOf<String>()

        coalescer.submit("preset_bus") { name ->
            delay(500L)
            completed.add(name)
        }
        delay(100L) // first is in flight
        coalescer.submit("preset_focus") { name ->
            delay(100L)
            completed.add(name)
        }

        advanceUntilIdle()
        assertEquals(listOf("preset_focus"), completed)
    }
}
