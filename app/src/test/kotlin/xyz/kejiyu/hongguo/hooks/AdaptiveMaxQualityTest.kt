package xyz.kejiyu.hongguo.hooks

import com.ss.ttvideoengine.Resolution
import com.ss.ttvideoengine.model.VideoModel
import org.junit.Assert.*
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class AdaptiveMaxQualityTest {
    @get:Rule val temp = TemporaryFolder()
    private fun field(name: String) = Hooks::class.java.getDeclaredField(name).apply { isAccessible = true }
    @Suppress("UNCHECKED_CAST")
    private fun controllers() = field("gControllerMaxResolution").get(Hooks) as MutableMap<Any, Any>

    @Before fun useDiscoveredFutureController() {
        val owner = "L${AdaptiveQualityController::class.java.name.replace('.', '/')};"
        val apk = QualityDexFixture.apk(temp.newFile(), QualityDexFixture.dex(QualityDexFixture.controller(owner)))
        val names = QualityTargetResolver.resolve(TargetNames.CN_PACKAGE, "99.99.99.99", TargetNames.CN_73318,
            AdaptiveQualityController::class.java.classLoader!!, listOf(apk.path)).names
        assertNotNull(names)
        field("gQualityNames").set(Hooks, names)
        controllers().clear()
    }

    @After fun resetFlags() {
        field("gMasterOn").setBoolean(Hooks, false)
        field("gMaxQualityOn").setBoolean(Hooks, false)
        controllers().clear()
    }

    private fun apply(controller: AdaptiveQualityController): Boolean {
        val highest = Hooks::class.java.getDeclaredMethod("findHighestResolution", Any::class.java)
            .apply { isAccessible = true }.invoke(Hooks, VideoModel())
        assertEquals(Resolution.ExtremelyHigh, highest)
        return Hooks::class.java.getDeclaredMethod("applyHighestViaController", Any::class.java, Any::class.java)
            .apply { isAccessible = true }.invoke(Hooks, controller, highest) as Boolean
    }

    @Test fun automaticallyDiscoveredNamesDriveRealNativeHelperAndRemainSilent() {
        val controller = AdaptiveQualityController()
        repeat(3) {
            controller.currentNew = Resolution.High
            assertTrue(apply(controller))
            assertEquals(Resolution.ExtremelyHigh, controller.engineNew.currentResolution)
            assertFalse(controller.manualNew)
        }
        controller.selectNew(Resolution.SuperHigh)
        assertTrue(controller.manualNew)
    }

    @Test fun masterAndFeatureOffDoNotReapplyBufferedHighestQuality() {
        val controller = AdaptiveQualityController()
        controllers()[controller] = Resolution.ExtremelyHigh
        val applyKnown = Hooks::class.java.getDeclaredMethod("applyHighestToKnownEngines").apply { isAccessible = true }
        field("gMasterOn").setBoolean(Hooks, false)
        field("gMaxQualityOn").setBoolean(Hooks, true)
        applyKnown.invoke(Hooks)
        assertEquals(Resolution.High, controller.currentNew)
        field("gMasterOn").setBoolean(Hooks, true)
        field("gMaxQualityOn").setBoolean(Hooks, false)
        applyKnown.invoke(Hooks)
        assertEquals(Resolution.High, controller.currentNew)
        field("gMaxQualityOn").setBoolean(Hooks, true)
        applyKnown.invoke(Hooks)
        assertEquals(Resolution.ExtremelyHigh, controller.currentNew)
        assertFalse(controller.manualNew)
    }

    @Test fun manualColdSelectionIsPreservedButExplicitEnablingStillAppliesHighest() {
        val controller = AdaptiveQualityController()
        controller.selectNew(Resolution.SuperHigh)
        field("gMasterOn").setBoolean(Hooks, true)
        field("gMaxQualityOn").setBoolean(Hooks, true)
        val pending = QualityPlaybackBuffer.Pending(controller.engineNew, controller, Resolution.ExtremelyHigh, 1,
            setOf("${controller.javaClass.name}#selectNew"))
        Hooks::class.java.getDeclaredMethod("replayDiscoveredQuality", QualityPlaybackBuffer.Pending::class.java)
            .apply { isAccessible = true }.invoke(Hooks, pending)
        assertEquals(Resolution.SuperHigh, controller.currentNew)
        assertTrue(controller.manualNew)
        assertEquals(Resolution.ExtremelyHigh, controllers()[controller])
        field("gMaxQualityOn").setBoolean(Hooks, false)
        field("gMaxQualityOn").setBoolean(Hooks, true)
        Hooks::class.java.getDeclaredMethod("applyHighestToKnownEngines").apply { isAccessible = true }.invoke(Hooks)
        assertEquals(Resolution.ExtremelyHigh, controller.currentNew)
        assertFalse(controller.manualNew)
    }
}
