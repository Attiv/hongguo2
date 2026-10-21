package xyz.kejiyu.hongguo.hooks

import java.io.File
import java.io.StringReader
import java.io.StringWriter
import java.lang.reflect.Modifier
import java.security.MessageDigest
import java.util.Properties
import java.util.zip.ZipFile

/** Successful DEX discovery is cached by installed code, never by version alone. */
internal object QualityTargetResolver {
    interface Cache { var record: String? }
    data class Result(val names: QualityTargetNames.Names?, val source: String, val fingerprint: String?)
    private const val SCHEMA = "quality-structure-2"
    private val dexName = Regex("classes(?:[2-9]|[1-9][0-9]+)?\\.dex")

    fun resolve(
        pkg: String, version: String?, fallback: TargetNames.Names, loader: ClassLoader,
        apkPaths: List<String>, cache: Cache? = null,
        scan: (List<String>) -> QualityTargetNames.Names? = { QualityDexScanner.discover(it) },
        report: (String) -> Unit = {},
    ): Result {
        if (pkg != TargetNames.CN_PACKAGE && pkg != TargetNames.OVERSEA_PACKAGE) return Result(null, "unresolved", null)
        val fingerprint = runCatching { fingerprint(pkg, apkPaths) }
            .onFailure { report("APK 指纹读取失败: ${it.message}") }.getOrNull()
        if (fingerprint != null && cache != null) {
            val saved = runCatching { decode(cache.record, fingerprint) }.getOrNull()
            if (saved != null && validate(saved, loader)) return Result(saved, "cache", fingerprint)
        }
        val found = runCatching { scan(apkPaths) }
            .onFailure { report("画质自动识别失败: ${it.message}") }.getOrNull()
        if (found != null && validate(found, loader)) {
            if (fingerprint != null && cache != null) runCatching {
                cache.record = encode(found, fingerprint)
            }.onFailure { report("画质识别缓存写入失败: ${it.message}") }
            return Result(found, "dex", fingerprint)
        }
        // An unknown version must not silently inherit an obsolete UI profile's
        // controller just because a similarly named class happens to exist.
        val normalized = version?.trim()?.substringBefore(' ')
        val verified = TargetNames.isSupported(pkg, normalized) ||
            (pkg == TargetNames.CN_PACKAGE && normalized in listOf("7.3.7.32", "7.3.9.32"))
        if (verified) {
            val legacy = QualityTargetNames.forVersion(pkg, normalized, fallback, loader)
            if (validate(legacy, loader)) return Result(legacy, "verified-map", fingerprint)
        }
        report("未找到唯一且可验证的画质入口，不安装猜测的旧版 Hook")
        return Result(null, "unresolved", fingerprint)
    }

    /** Reflection checks cache/member identity, but never runs host constructors. */
    fun validate(names: QualityTargetNames.Names, loader: ClassLoader): Boolean = runCatching {
        val clazz = Class.forName(names.resolutionController, false, loader)
        val engine = clazz.getDeclaredField(names.resolutionEngineField)
        require(!Modifier.isStatic(engine.modifiers) && engine.type.name == "com.ss.ttvideoengine.TTVideoEngine")
        require(modelMethods(names, clazz).isNotEmpty())
        if (names.resolutionApplyMethod.isNotBlank()) require(clazz.declaredMethods.count {
            it.name == names.resolutionApplyMethod && !Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE &&
                it.parameterTypes.map(Class<*>::getName) == listOf("com.ss.ttvideoengine.Resolution")
        } == 1)
        if (names.resolutionUserSelectionField.isNotBlank()) {
            val marker = clazz.getDeclaredField(names.resolutionUserSelectionField)
            require(!Modifier.isStatic(marker.modifiers) && marker.type == Boolean::class.javaPrimitiveType)
            require(clazz.declaredMethods.any { it.name == "onVideoStreamBitrateChanged" &&
                it.parameterTypes.map(Class<*>::getName) == listOf("com.ss.ttvideoengine.Resolution", "int") })
        }
        true
    }.getOrDefault(false)

    fun modelMethods(names: QualityTargetNames.Names, clazz: Class<*>): List<java.lang.reflect.Method> {
        val candidates = clazz.declaredMethods.filter { !Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE &&
            it.parameterTypes.firstOrNull()?.name == "com.ss.ttvideoengine.model.VideoModel" }
        return if (names.resolutionModelSignatures.isNotEmpty()) {
            require(names.resolutionModelSignatures.distinct().size == names.resolutionModelSignatures.size)
            names.resolutionModelSignatures.map { signature ->
                candidates.single { modelSignature(it) == signature && it.name in names.resolutionModelMethods }
            }
        } else names.resolutionModelMethods.map { name -> candidates.single { it.name == name } }
    }

    private fun modelSignature(method: java.lang.reflect.Method): String {
        fun type(clazz: Class<*>): String = when (clazz) {
            Void.TYPE -> "V"; java.lang.Boolean.TYPE -> "Z"; java.lang.Byte.TYPE -> "B"
            java.lang.Character.TYPE -> "C"; java.lang.Short.TYPE -> "S"; Integer.TYPE -> "I"
            java.lang.Long.TYPE -> "J"; java.lang.Float.TYPE -> "F"; java.lang.Double.TYPE -> "D"
            else -> if (clazz.isArray) clazz.name.replace('.', '/') else "L${clazz.name.replace('.', '/')};"
        }
        return method.name + method.parameterTypes.joinToString("", "(", ")", transform = ::type) + type(method.returnType)
    }

    private fun fingerprint(pkg: String, apkPaths: List<String>): String {
        require(apkPaths.isNotEmpty()) { "no APK paths" }
        val digest = MessageDigest.getInstance("SHA-256")
        fun add(text: String) { digest.update(text.toByteArray(Charsets.UTF_8)); digest.update(0.toByte()) }
        add(SCHEMA); add(pkg)
        for (path in apkPaths.distinct().sorted()) {
            val file = File(path)
            add(file.canonicalPath); add(file.length().toString()); add(file.lastModified().toString())
            ZipFile(file).use { zip -> zip.entries().asSequence().filter { dexName.matches(it.name) }
                .sortedBy { it.name }.forEach { entry ->
                    add(entry.name); add(entry.crc.toString()); add(entry.size.toString())
                }
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun encode(names: QualityTargetNames.Names, fingerprint: String): String = Properties().apply {
        setProperty("fingerprint", fingerprint)
        setProperty("controller", names.resolutionController)
        setProperty("models", names.resolutionModelMethods.joinToString(","))
        setProperty("engine", names.resolutionEngineField)
        setProperty("apply", names.resolutionApplyMethod)
        setProperty("marker", names.resolutionUserSelectionField)
        setProperty("signatures", names.resolutionModelSignatures.joinToString("|"))
    }.let { properties -> StringWriter().also { properties.store(it, SCHEMA) }.toString() }

    private fun decode(record: String?, fingerprint: String): QualityTargetNames.Names? {
        if (record == null) return null
        val p = Properties().apply { load(StringReader(record)) }
        if (p.getProperty("fingerprint") != fingerprint) return null
        // Only native discoveries are cached. A damaged record must not turn
        // into the legacy engine-only path or lose automatic-banner cleanup.
        if (p.getProperty("apply").isNullOrBlank() || p.getProperty("marker").isNullOrBlank() ||
            p.getProperty("signatures").isNullOrBlank()) return null
        return QualityTargetNames.Names(
            p.getProperty("controller") ?: return null,
            p.getProperty("models")?.split(',')?.filter(String::isNotBlank) ?: return null,
            p.getProperty("engine") ?: return null,
            p.getProperty("apply") ?: return null,
            p.getProperty("marker") ?: return null,
            p.getProperty("signatures")!!.split('|'),
        )
    }
}
