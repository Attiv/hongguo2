package xyz.kejiyu.hongguo.hooks

import com.ss.ttvideoengine.Resolution
import org.junit.Assert.*
import org.junit.Test

class QualityPlaybackBufferTest {
    private val controller = AdaptiveQualityController()
    private val engine get() = controller.engineNew
    private fun rememberController(buffer: QualityPlaybackBuffer) {
        buffer.complete(buffer.controller(engine, controller), true)
    }

    @Test fun firstModelIsRetainedWhileBackgroundDiscoveryIsRunning() {
        val buffer = QualityPlaybackBuffer()
        buffer.complete(buffer.model(engine, Resolution.ExtremelyHigh), true)
        rememberController(buffer)
        val ready = mutableListOf<QualityPlaybackBuffer.Pending>()
        buffer.close(ready::add)
        val pending = buffer.consume(ready.single())!!
        assertSame(controller, pending.controller)
        assertSame(engine, pending.engine)
        assertEquals(Resolution.ExtremelyHigh, pending.highest)
        assertNull(buffer.consume(ready.single()))
    }

    @Test fun inFlightModelCompletingAfterDiscoveryStillGetsReplayed() {
        val buffer = QualityPlaybackBuffer()
        rememberController(buffer)
        val inFlight = buffer.model(engine, Resolution.ExtremelyHigh)
        val ready = mutableListOf<QualityPlaybackBuffer.Pending>()
        buffer.close(ready::add)
        assertTrue(ready.isEmpty())
        buffer.complete(inFlight, true)
        assertEquals(Resolution.ExtremelyHigh, buffer.consume(ready.single())?.highest)
    }

    @Test fun manualSelectionDuringDiscoveryIsRetainedUntilReplayIsConsumed() {
        val buffer = QualityPlaybackBuffer()
        rememberController(buffer)
        buffer.complete(buffer.model(engine, Resolution.ExtremelyHigh), true)
        val ready = mutableListOf<QualityPlaybackBuffer.Pending>()
        buffer.close(ready::add)
        val manual = "${controller.javaClass.name}#selectNew"
        buffer.selection(engine, setOf(manual))
        assertTrue(manual in buffer.consume(ready.single())!!.selectionCallers)
    }

    @Test fun newerModelAfterCloseInvalidatesQueuedOldReplay() {
        val buffer = QualityPlaybackBuffer()
        rememberController(buffer)
        buffer.complete(buffer.model(engine, Resolution.ExtremelyHigh), true)
        val ready = mutableListOf<QualityPlaybackBuffer.Pending>()
        buffer.close(ready::add)
        assertNull(buffer.model(engine, Resolution.SuperHigh))
        assertNull(buffer.consume(ready.single()))
    }

    @Test fun failedModelAndReleasedCallbackAreNotReplayed() {
        val buffer = QualityPlaybackBuffer()
        rememberController(buffer)
        buffer.complete(buffer.model(engine, Resolution.ExtremelyHigh), false)
        val ready = mutableListOf<QualityPlaybackBuffer.Pending>()
        buffer.close(ready::add)
        assertTrue(ready.isEmpty())
        val second = QualityPlaybackBuffer()
        rememberController(second)
        second.complete(second.model(engine, Resolution.ExtremelyHigh), true)
        second.complete(second.controller(engine, null), true)
        second.close(ready::add)
        assertTrue(ready.isEmpty())
    }
}
