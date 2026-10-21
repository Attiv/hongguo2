package xyz.kejiyu.hongguo.hooks

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class QualityDexScannerTest {
    @get:Rule val temp = TemporaryFolder()

    private fun discover(vararg classes: org.jf.dexlib2.immutable.ImmutableClassDef): QualityTargetNames.Names? =
        QualityDexScanner.discover(listOf(QualityDexFixture.apk(temp.newFile(), QualityDexFixture.dex(*classes)).path))

    @Test fun discoversRenamedClassMethodsAndFieldsWithoutAnyVersionOrStrings() {
        val names = requireNotNull(discover(QualityDexFixture.controller()))
        assertEquals("future.renamed.Player", names.resolutionController)
        assertEquals(listOf("loadNew", "prepareNew"), names.resolutionModelMethods)
        assertEquals("engineNew", names.resolutionEngineField)
        assertEquals("selectNew", names.resolutionApplyMethod)
        assertEquals("manualNew", names.resolutionUserSelectionField)
    }

    @Test fun arbitraryFutureObfuscationDoesNotRequireUpdatingTheModule() {
        val names = requireNotNull(discover(QualityDexFixture.controller(
            owner = "Lunknown/version999/z;", apply = "xx", engine = "aa", marker = "zz",
        )))
        assertEquals("unknown.version999.z", names.resolutionController)
        assertEquals("xx", names.resolutionApplyMethod)
        assertEquals("aa", names.resolutionEngineField)
        assertEquals("zz", names.resolutionUserSelectionField)
    }

    @Test fun refusesAmbiguousManualMarkersRatherThanGuessingABoolean() {
        assertNull(discover(QualityDexFixture.controller(ambiguousMarker = true)))
    }

    @Test fun refusesUnrelatedControllerWithoutNativeEngineSelection() {
        assertNull(discover(QualityDexFixture.controller(configureEngine = false)))
    }

    @Test fun refusesStaticLookalikeSelection() {
        assertNull(discover(QualityDexFixture.controller(staticApply = true)))
    }

    @Test fun refusesTwoEquallyValidControllersAcrossDexFiles() {
        val apk = QualityDexFixture.apk(temp.newFile(),
            QualityDexFixture.dex(QualityDexFixture.controller()),
            QualityDexFixture.dex(QualityDexFixture.controller(owner = "Lother/Player;")),
        )
        assertNull(QualityDexScanner.discover(listOf(apk.path)))
    }

    @Test fun scansSplitApksAndNonPrimaryDex() {
        val base = QualityDexFixture.apk(temp.newFile(), QualityDexFixture.dex())
        val split = QualityDexFixture.apk(temp.newFile(), QualityDexFixture.dex(),
            QualityDexFixture.dex(QualityDexFixture.controller()))
        assertEquals("selectNew", QualityDexScanner.discover(listOf(base.path, split.path))?.resolutionApplyMethod)
    }

    @Test fun corruptDexDoesNotBecomeASuccessfulMatch() {
        val apk = QualityDexFixture.apk(temp.newFile(), byteArrayOf(1, 2, 3))
        assertNull(QualityDexScanner.discover(listOf(apk.path)))
    }

    @Test fun refusesMarkerWhichCallbackDoesNotClear() {
        assertNull(discover(QualityDexFixture.controller(clearMarker = false)))
    }

    @Test fun refusesInverseSelectionMarkerSemantics() {
        assertNull(discover(QualityDexFixture.controller(armMarker = false)))
    }

    @Test fun followsBranchesRatherThanConfusingUnrelatedRegisterReuseWithMarkerValue() {
        assertNotNull(discover(QualityDexFixture.controller(branchedClear = true)))
    }
}
