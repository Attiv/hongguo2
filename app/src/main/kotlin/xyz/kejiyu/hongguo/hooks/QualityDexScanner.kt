package xyz.kejiyu.hongguo.hooks

import org.jf.dexlib2.Opcode
import org.jf.dexlib2.dexbacked.DexBackedDexFile
import org.jf.dexlib2.iface.ClassDef
import org.jf.dexlib2.iface.Method
import org.jf.dexlib2.iface.instruction.ReferenceInstruction
import org.jf.dexlib2.iface.instruction.OneRegisterInstruction
import org.jf.dexlib2.iface.instruction.TwoRegisterInstruction
import org.jf.dexlib2.iface.instruction.NarrowLiteralInstruction
import org.jf.dexlib2.iface.instruction.OffsetInstruction
import org.jf.dexlib2.iface.instruction.SwitchPayload
import org.jf.dexlib2.iface.instruction.Instruction
import org.jf.dexlib2.iface.reference.FieldReference
import org.jf.dexlib2.iface.reference.MethodReference
import java.util.zip.ZipFile

/** Reads host bytecode without loading/initializing its obfuscated classes. */
internal object QualityDexScanner {
    const val ENGINE = "Lcom/ss/ttvideoengine/TTVideoEngine;"
    const val RESOLUTION = "Lcom/ss/ttvideoengine/Resolution;"
    const val MODEL = "Lcom/ss/ttvideoengine/model/VideoModel;"
    private val dexName = Regex("classes(?:[2-9]|[1-9][0-9]+)?\\.dex")

    fun discover(apkPaths: List<String>, report: (String) -> Unit = {}): QualityTargetNames.Names? {
        val found = mutableListOf<QualityTargetNames.Names>()
        try {
            for (path in apkPaths.distinct()) ZipFile(path).use { zip ->
                for (entry in zip.entries().asSequence().filter { dexName.matches(it.name) }) {
                    // Keep at most one DEX byte buffer live at a time.
                    val dex = zip.getInputStream(entry).use { DexBackedDexFile(null, it.readBytes()) }
                    for (clazz in dex.classes) inspect(clazz)?.let(found::add)
                }
            }
        } catch (e: Exception) {
            report("DEX 读取失败: ${e.javaClass.simpleName}: ${e.message}")
            return null
        }
        val unique = found.distinct()
        if (unique.size != 1) report("画质结构候选=${unique.size}，拒绝猜测")
        return unique.singleOrNull()
    }

    private data class Field(val name: String, val type: String)
    private data class Call(val owner: String, val name: String, val params: List<String>, val result: String)
    private data class Code(val reads: Set<Field>, val writes: Set<Field>, val calls: Set<Call>,
        val trueWrites: Set<Field>, val falseWrites: Set<Field>)

    private fun code(method: Method): Code {
        val reads = mutableSetOf<Field>()
        val writes = mutableSetOf<Field>()
        val calls = mutableSetOf<Call>()
        val trueWrites = mutableSetOf<Field>()
        val falseWrites = mutableSetOf<Field>()
        val implementation = method.implementation ?: return Code(reads, writes, calls, trueWrites, falseWrites)
        val instructions = implementation.instructions.toList()
        val self = implementation.registerCount - 1 - method.parameterTypes.size -
            method.parameterTypes.count { it.toString() == "J" || it.toString() == "D" }
        // Must-constant dataflow: a boolean write is proved only if every normal
        // predecessor agrees. Exception-handler flow is deliberately unproven.
        val constants = if (implementation.tryBlocks.isEmpty()) constants(instructions) else emptyMap()
        for ((index, instruction) in instructions.withIndex()) {
            val reference = (instruction as? ReferenceInstruction)?.reference ?: continue
            when (reference) {
                is FieldReference -> if (reference.definingClass == method.definingClass &&
                    (instruction as? TwoRegisterInstruction)?.registerB == self) {
                    val field = Field(reference.name, reference.type)
                    when (instruction.opcode) {
                        Opcode.IGET_OBJECT, Opcode.IGET_BOOLEAN -> reads += field
                        Opcode.IPUT_OBJECT -> writes += field
                        Opcode.IPUT_BOOLEAN -> {
                            writes += field
                            when (constants[index]?.get((instruction as OneRegisterInstruction).registerA)) {
                                1 -> trueWrites += field
                                0 -> falseWrites += field
                            }
                        }
                        else -> Unit
                    }
                }
                is MethodReference -> calls += Call(reference.definingClass, reference.name,
                    reference.parameterTypes.map { it.toString() }, reference.returnType)
            }
        }
        return Code(reads, writes, calls, trueWrites, falseWrites)
    }

    private fun constants(instructions: List<Instruction>): Map<Int, Map<Int, Int>> {
        if (instructions.isEmpty()) return emptyMap()
        val addresses = mutableListOf<Int>()
        var address = 0
        for (instruction in instructions) { addresses += address; address += instruction.codeUnits }
        val indices = addresses.withIndex().associate { it.value to it.index }
        val states = mutableMapOf<Int, Map<Int, Int>>(0 to emptyMap())
        val queue = java.util.ArrayDeque<Int>().apply { add(0) }
        while (queue.isNotEmpty()) {
            val index = queue.removeFirst()
            val input = states.getValue(index)
            val output = input.toMutableMap()
            val instruction = instructions[index]
            val register = (instruction as? OneRegisterInstruction)?.registerA
            if (register != null && instruction.opcode.setsRegister()) {
                output.remove(register)
                if (instruction.opcode.setsWideRegister()) output.remove(register + 1)
                when (instruction.opcode) {
                    Opcode.CONST_4, Opcode.CONST_16, Opcode.CONST ->
                        output[register] = (instruction as NarrowLiteralInstruction).narrowLiteral
                    Opcode.MOVE, Opcode.MOVE_FROM16, Opcode.MOVE_16 ->
                        input[(instruction as TwoRegisterInstruction).registerB]?.let { output[register] = it }
                    else -> Unit
                }
            }
            val successors = mutableSetOf<Int>()
            if (instruction.opcode.canContinue() && index + 1 < instructions.size) successors += index + 1
            if (instruction is OffsetInstruction) {
                val target = addresses[index] + instruction.codeOffset
                when (instruction.opcode) {
                    Opcode.FILL_ARRAY_DATA -> Unit // payload is data, not an edge
                    Opcode.PACKED_SWITCH, Opcode.SPARSE_SWITCH -> {
                        val payload = indices[target]?.let { instructions[it] as? SwitchPayload }
                        if (payload == null) return emptyMap()
                        for (element in payload.switchElements) {
                            successors += indices[addresses[index] + element.offset] ?: return emptyMap()
                        }
                    }
                    else -> successors += indices[target] ?: return emptyMap()
                }
            }
            for (next in successors) {
                val old = states[next]
                val merged = if (old == null) output.toMap() else old.filter { (reg, value) -> output[reg] == value }
                if (old != merged) { states[next] = merged; queue.add(next) }
            }
        }
        return states
    }

    private fun isInstanceVoid(method: Method) = method.returnType == "V" &&
        method.accessFlags and 8 == 0 && method.implementation != null

    private fun inspect(clazz: ClassDef): QualityTargetNames.Names? {
        if (clazz.instanceFields.none { it.type == ENGINE }) return null
        val methods = clazz.methods.filter(::isInstanceVoid)
        val callback = methods.singleOrNull {
            it.name == "onVideoStreamBitrateChanged" && it.parameterTypes.map(CharSequence::toString) == listOf(RESOLUTION, "I")
        } ?: return null
        val callbackCode = code(callback)
        val config = Call(ENGINE, "configResolution", listOf(RESOLUTION), "V")
        val setModel = Call(ENGINE, "setVideoModel", listOf(MODEL), "V")
        val selections = methods.filter { it.parameterTypes.map(CharSequence::toString) == listOf(RESOLUTION) }
            .mapNotNull { method ->
                val body = code(method)
                if (config !in body.calls) return@mapNotNull null
                val engine = body.reads.filter { it.type == ENGINE }.singleOrNull() ?: return@mapNotNull null
                val resolution = (body.writes intersect callbackCode.reads)
                    .filter { it.type == RESOLUTION }.singleOrNull() ?: return@mapNotNull null
                // The automatic marker is written by native selection AND read
                // and cleared by the SDK bitrate callback. Other booleans do not
                // qualify; multiple qualifying fields are deliberately rejected.
                val marker = (body.trueWrites intersect callbackCode.reads intersect callbackCode.falseWrites)
                    .filter { it.type == "Z" }.singleOrNull() ?: return@mapNotNull null
                val declared = clazz.instanceFields.map { Field(it.name, it.type) }.toSet()
                if (!declared.containsAll(listOf(engine, resolution, marker))) return@mapNotNull null
                Triple(method.name, engine.name, marker.name)
            }.singleOrNull() ?: return null
        val models = methods.filter { it.parameterTypes.firstOrNull()?.toString() == MODEL }
            .filter { val calls = code(it).calls; config in calls || setModel in calls }
            .sortedBy { it.name + it.parameterTypes.joinToString("") }
        if (models.isEmpty()) return null
        return QualityTargetNames.Names(
            clazz.type.removePrefix("L").removeSuffix(";").replace('/', '.'),
            models.map { it.name }.distinct(), selections.second, selections.first, selections.third,
            models.map { it.name + it.parameterTypes.joinToString("", "(", ")") + it.returnType },
        )
    }
}
