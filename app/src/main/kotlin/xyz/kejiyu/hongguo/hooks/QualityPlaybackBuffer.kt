package xyz.kejiyu.hongguo.hooks

import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Cold-start observation only: it never configures the SDK or owns a player. */
internal class QualityPlaybackBuffer {
    data class Pending(val engine: Any, val controller: Any, val highest: Any, val generation: Int,
        val selectionCallers: Set<String> = emptySet())
    data class Ticket(val engine: Any, val generation: Int, val model: Boolean, val callback: Any? = null)
    private class State {
        var controller: WeakReference<Any>? = null
        var highest: Any? = null
        var generation = 0
        var inFlight = 0
        var emitted = false
        val selectionCallers = mutableSetOf<String>()
    }
    private val states = WeakHashMap<Any, State>()
    private var closed = false
    private var ready: ((Pending) -> Unit)? = null

    @Synchronized fun controller(engine: Any, controller: Any?): Ticket? {
        if (closed && !states.containsKey(engine)) return null
        val state = states.getOrPut(engine, ::State)
        state.controller = controller?.let(::WeakReference)
        if (controller == null) state.highest = null
        if (closed) return null
        state.inFlight++
        return Ticket(engine, state.generation, false, controller)
    }

    fun model(engine: Any, highest: Any?): Ticket? = modelIfOpen(engine) { highest }

    @Synchronized fun modelIfOpen(engine: Any, highest: () -> Any?): Ticket? {
        if (closed) {
            // A model covered by the installed native hooks supersedes any old
            // UI-thread replay that is still queued for this recycled engine.
            states[engine]?.apply { generation++; this.highest = null }
            return null
        }
        val state = states.getOrPut(engine, ::State)
        state.generation++
        state.highest = highest()
        state.selectionCallers.clear()
        state.inFlight++
        return Ticket(engine, state.generation, true)
    }

    @Synchronized fun selection(engine: Any, callers: Set<String>) {
        states[engine]?.let { if (it.highest != null) it.selectionCallers += callers }
    }

    @Synchronized fun observeSelection(engine: Any, callers: () -> Set<String>) {
        states[engine]?.let { if (it.highest != null) it.selectionCallers += callers() }
    }

    fun complete(ticket: Ticket?, success: Boolean) {
        if (ticket == null) return
        val delivery = synchronized(this) {
            val state = states[ticket.engine] ?: return
            state.inFlight--
            if (!success) {
                if (ticket.model && ticket.generation == state.generation) state.highest = null
                if (!ticket.model && state.controller?.get() === ticket.callback) state.controller = null
            }
            pending(ticket.engine, state)?.let { ready to it }
        }
        delivery?.first?.invoke(delivery.second)
    }

    fun close(consumer: (Pending) -> Unit) {
        val pending = synchronized(this) {
            check(!closed)
            closed = true
            ready = consumer
            states.entries.toList().mapNotNull { (engine, state) -> pending(engine, state) }
        }
        pending.forEach(consumer)
    }

    /** Must run under the monitor. In-flight calls are delivered on completion. */
    private fun pending(engine: Any, state: State): Pending? {
        if (!closed || state.inFlight != 0 || state.emitted) return null
        val controller = state.controller?.get()
        val highest = state.highest
        if (controller == null || highest == null) {
            states.remove(engine)
            return null
        }
        state.emitted = true
        return Pending(engine, controller, highest, state.generation)
    }

    @Synchronized fun consume(pending: Pending): Pending? {
        val state = states[pending.engine] ?: return null
        if (state.inFlight != 0) return null
        states.remove(pending.engine)
        if (state.generation != pending.generation || state.controller?.get() !== pending.controller) return null
        return pending.copy(selectionCallers = state.selectionCallers.toSet())
    }
}
