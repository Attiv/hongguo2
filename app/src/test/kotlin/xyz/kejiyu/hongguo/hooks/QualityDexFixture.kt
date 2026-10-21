package xyz.kejiyu.hongguo.hooks

import org.jf.dexlib2.Opcode
import org.jf.dexlib2.Opcodes
import org.jf.dexlib2.iface.instruction.Instruction
import org.jf.dexlib2.immutable.*
import org.jf.dexlib2.immutable.instruction.*
import org.jf.dexlib2.immutable.reference.*
import org.jf.dexlib2.writer.io.MemoryDataStore
import org.jf.dexlib2.writer.pool.DexPool
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal object QualityDexFixture {
    const val ENGINE = "Lcom/ss/ttvideoengine/TTVideoEngine;"
    const val RESOLUTION = "Lcom/ss/ttvideoengine/Resolution;"
    const val MODEL = "Lcom/ss/ttvideoengine/model/VideoModel;"

    fun controller(
        owner: String = "Lfuture/renamed/Player;",
        apply: String = "selectNew",
        engine: String = "engineNew",
        marker: String = "manualNew",
        ambiguousMarker: Boolean = false,
        configureEngine: Boolean = true,
        staticApply: Boolean = false,
        clearMarker: Boolean = true,
        armMarker: Boolean = true,
        branchedClear: Boolean = false,
    ): ImmutableClassDef {
        fun field(name: String, type: String) = ImmutableField(owner, name, type, 1, null, emptyList(), emptySet())
        fun access(op: Opcode, name: String, type: String) =
            ImmutableInstruction22c(op, 1, 0, ImmutableFieldReference(owner, name, type))
        fun invoke(name: String, arg: String) = ImmutableInstruction35c(
            Opcode.INVOKE_VIRTUAL, 2, 1, 2, 0, 0, 0, ImmutableMethodReference(ENGINE, name, listOf(arg), "V"),
        )
        fun method(name: String, params: List<String>, instructions: List<Instruction>, flags: Int = 1) =
            ImmutableMethod(owner, name, params.map { ImmutableMethodParameter(it, emptySet(), null) }, "V", flags,
                emptySet(), emptySet(), ImmutableMethodImplementation(8,
                    instructions.map { instruction ->
                        if (instruction is ImmutableInstruction22c) ImmutableInstruction22c(
                            instruction.opcode, instruction.registerA,
                            8 - 1 - params.size - params.count { it == "J" || it == "D" }, instruction.reference,
                        ) else instruction
                    } + ImmutableInstruction10x(Opcode.RETURN_VOID), emptyList(), emptyList()))
        val callback = mutableListOf<Instruction>(
            access(Opcode.IGET_OBJECT, "currentNew", RESOLUTION),
            access(Opcode.IGET_BOOLEAN, marker, "Z"),
            ImmutableInstruction11n(Opcode.CONST_4, 1, if (clearMarker) 0 else 1),
            access(Opcode.IPUT_BOOLEAN, marker, "Z"),
        )
        val select = mutableListOf<Instruction>(
            access(Opcode.IGET_OBJECT, engine, ENGINE),
            access(Opcode.IPUT_OBJECT, "currentNew", RESOLUTION),
            ImmutableInstruction11n(Opcode.CONST_4, 1, if (armMarker) 1 else 0),
            access(Opcode.IPUT_BOOLEAN, marker, "Z"),
            // Unrelated boolean must never be mistaken for the manual marker.
            access(Opcode.IPUT_BOOLEAN, "switching", "Z"),
        )
        if (configureEngine) select += invoke("configResolution", RESOLUTION)
        if (ambiguousMarker) {
            callback += access(Opcode.IGET_BOOLEAN, "switching", "Z")
            callback += ImmutableInstruction11n(Opcode.CONST_4, 1, 0)
            callback += access(Opcode.IPUT_BOOLEAN, "switching", "Z")
        }
        if (branchedClear) {
            callback.clear()
            callback += access(Opcode.IGET_OBJECT, "currentNew", RESOLUTION)
            callback += access(Opcode.IGET_BOOLEAN, marker, "Z")
            callback += ImmutableInstruction11n(Opcode.CONST_4, 1, 0)
            callback += ImmutableInstruction21t(Opcode.IF_EQZ, 7, 4)
            callback += ImmutableInstruction11n(Opcode.CONST_4, 1, 1)
            callback += ImmutableInstruction10t(Opcode.GOTO, 3)
            callback += access(Opcode.IPUT_BOOLEAN, marker, "Z")
        }
        return ImmutableClassDef(owner, 1, "Ljava/lang/Object;",
            listOf("Lcom/ss/ttvideoengine/VideoEngineCallback;"), null, emptyList(),
            listOf(field(engine, ENGINE), field("currentNew", RESOLUTION), field(marker, "Z"), field("switching", "Z")),
            listOf(
                method("onVideoStreamBitrateChanged", listOf(RESOLUTION, "I"), callback),
                method(apply, listOf(RESOLUTION), select, if (staticApply) 9 else 1),
                method("loadNew", listOf(MODEL), listOf(invoke("configResolution", RESOLUTION))),
                method("loadNew", listOf(MODEL, "Ljava/lang/String;"), emptyList()),
                method("prepareNew", listOf(MODEL, "J", "Ljava/lang/String;"), listOf(invoke("setVideoModel", MODEL))),
                method("unrelatedModelMethod", listOf(MODEL), emptyList()),
            ))
    }

    fun dex(vararg classes: ImmutableClassDef): ByteArray {
        val store = MemoryDataStore()
        return try {
            DexPool.writeTo(store, ImmutableDexFile(Opcodes.forApi(28), classes.toList()))
            store.data
        } finally { store.close() }
    }

    fun apk(file: File, vararg dexEntries: ByteArray): File {
        ZipOutputStream(file.outputStream()).use { zip ->
            dexEntries.forEachIndexed { i, bytes ->
                zip.putNextEntry(ZipEntry(if (i == 0) "classes.dex" else "classes${i + 1}.dex"))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return file
    }
}
