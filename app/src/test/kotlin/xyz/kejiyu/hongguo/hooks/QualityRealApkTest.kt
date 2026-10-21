package xyz.kejiyu.hongguo.hooks

import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class QualityRealApkTest {
    @Test fun discoversRealApksWithoutConsultingAnyVersionMapping() {
        val paths = System.getenv("HONGGUO_QUALITY_APKS").orEmpty().split(File.pathSeparator).filter(String::isNotBlank)
        assumeTrue("Set HONGGUO_QUALITY_APKS to run private APK integration checks", paths.isNotEmpty())
        for (path in paths) {
            val start = System.nanoTime()
            val names = QualityDexScanner.discover(listOf(path), ::println)
            println("${File(path).name}: $names | ${(System.nanoTime() - start) / 1_000_000}ms")
            assertNotNull("No unique native quality chain found in $path", names)
            assertTrue(names!!.resolutionModelMethods.isNotEmpty())
            assertTrue(names.resolutionUserSelectionField.isNotBlank())
            when {
                "7.3.7.32" in path -> {
                    assertEquals("l35.w", names.resolutionController)
                    assertEquals("q", names.resolutionApplyMethod)
                }
                "7.3.9.32" in path -> {
                    assertEquals("e65.w", names.resolutionController)
                    assertEquals("r", names.resolutionApplyMethod)
                }
            }
        }
    }
}
