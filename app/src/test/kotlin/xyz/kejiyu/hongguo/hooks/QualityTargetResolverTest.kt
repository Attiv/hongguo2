package xyz.kejiyu.hongguo.hooks

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class QualityTargetResolverTest {
    @get:Rule val temp = TemporaryFolder()
    private class Cache : QualityTargetResolver.Cache { override var record: String? = null }
    private val loader = AdaptiveQualityController::class.java.classLoader!!
    private val owner = "L${AdaptiveQualityController::class.java.name.replace('.', '/')};"
    private fun apk() = QualityDexFixture.apk(temp.newFile(), QualityDexFixture.dex(QualityDexFixture.controller(owner)))
    private fun resolve(file: File, cache: Cache, version: String = "99.99.99.99",
        fallback: TargetNames.Names = TargetNames.CN_73318,
        scan: (List<String>) -> QualityTargetNames.Names? = { QualityDexScanner.discover(it) },
    ) = QualityTargetResolver.resolve(TargetNames.CN_PACKAGE, version, fallback, loader, listOf(file.path), cache, scan)

    @Test fun unknownFutureVersionUsesBytecodeDiscoveryInsteadOfOldVersionMap() {
        val result = resolve(apk(), Cache())
        assertEquals("dex", result.source)
        assertEquals(AdaptiveQualityController::class.java.name, result.names?.resolutionController)
        assertEquals("manualNew", result.names?.resolutionUserSelectionField)
    }

    @Test fun sameApkUsesValidatedCacheWithoutRescanning() {
        val file = apk(); val cache = Cache(); var scans = 0
        val scan = { paths: List<String> -> scans++; QualityDexScanner.discover(paths) }
        val first = resolve(file, cache, scan = scan)
        val second = resolve(file, cache, scan = scan)
        assertEquals(first.names, second.names)
        assertEquals("cache", second.source)
        assertEquals(1, scans)
    }

    @Test fun replacedDexAtSamePathAndVersionInvalidatesCache() {
        val file = apk(); val cache = Cache(); var scans = 0
        val scan = { paths: List<String> -> scans++; QualityDexScanner.discover(paths) }
        val first = resolve(file, cache, scan = scan)
        val mtime = file.lastModified()
        QualityDexFixture.apk(file, QualityDexFixture.dex(QualityDexFixture.controller(owner)), QualityDexFixture.dex())
        file.setLastModified(mtime)
        val second = resolve(file, cache, scan = scan)
        assertEquals("dex", second.source)
        assertNotEquals(first.fingerprint, second.fingerprint)
        assertEquals(2, scans)
    }

    @Test fun corruptCacheIsIgnoredAndRebuilt() {
        val result = resolve(apk(), Cache().apply { record = "broken=\\uXXXX" })
        assertEquals("dex", result.source)
        assertNotNull(result.names)
    }

    @Test fun cacheWithStaleRuntimeMembersIsNotTrusted() {
        val file = apk(); val cache = Cache()
        resolve(file, cache)
        cache.record = cache.record!!.replace("selectNew", "doesNotExist")
        assertEquals("dex", resolve(file, cache).source)
    }

    @Test fun discoveredClassMustAlsoMatchActualRuntimeSignatures() {
        val file = QualityDexFixture.apk(temp.newFile(), QualityDexFixture.dex(QualityDexFixture.controller()))
        val cache = Cache()
        assertNull(resolve(file, cache).names)
        assertNull(cache.record)
    }

    private fun legacyProfile() = TargetNames.CN_73318.copy(
        resolutionController = AdaptiveQualityController::class.java.name,
        resolutionModelMethods = listOf("prepareNew"),
        resolutionEngineField = "engineNew", resolutionApplyMethod = "selectNew",
    )

    @Test fun unknownVersionNeverSilentlyFallsBackToOldController() {
        val file = QualityDexFixture.apk(temp.newFile(), QualityDexFixture.dex())
        val result = resolve(file, Cache(), fallback = legacyProfile())
        assertEquals("unresolved", result.source)
        assertNull(result.names)
    }

    @Test fun verifiedOlderVersionCanUseValidatedLegacyFallback() {
        val file = QualityDexFixture.apk(temp.newFile(), QualityDexFixture.dex())
        val result = resolve(file, Cache(), "7.3.3.18", legacyProfile())
        assertEquals("verified-map", result.source)
        assertEquals("selectNew", result.names?.resolutionApplyMethod)
    }

    @Test fun discoveryFailureDoesNotBreakVerifiedFallback() {
        val result = resolve(apk(), Cache(), "7.3.3.18", legacyProfile()) { error("scan failed") }
        assertEquals("verified-map", result.source)
    }

    @Test fun invalidCachedMarkerTypeIsRejected() {
        val file = apk(); val cache = Cache()
        resolve(file, cache)
        cache.record = cache.record!!.replace("manualNew", "currentNew")
        assertEquals("dex", resolve(file, cache).source)
    }

    @Test fun cacheCannotSilentlyLoseTheAutomaticSelectionMarker() {
        val file = apk(); val cache = Cache()
        resolve(file, cache)
        cache.record = cache.record!!.replace("manualNew", "")
        assertEquals("dex", resolve(file, cache).source)
    }

    @Test fun onlyStructurallyVerifiedOverloadsSurviveDiscoveryAndCache() {
        val file = apk(); val cache = Cache()
        resolve(file, cache)
        val result = resolve(file, cache)
        assertEquals("cache", result.source)
        val methods = QualityTargetResolver.modelMethods(result.names!!, AdaptiveQualityController::class.java)
        assertEquals(2, methods.size)
        assertEquals(1, methods.single { it.name == "loadNew" }.parameterCount)
    }
}
