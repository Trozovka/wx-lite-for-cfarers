package com.trozovka.wxlite.data

/**
 * The list of waypoints on the route screen: add one at a time, delete any,
 * and take the last delete back with Undo. Plain logic, no screen, so it is
 * tested without a phone. [T] is whatever a row holds.
 */
class WaypointList<T>(initial: List<T> = emptyList(), val max: Int = MAX_WAYPOINTS) {
    private val rows = ArrayList<T>(initial.take(max))

    /** What the last delete took away, so Undo can put it back in place. */
    private var undo: List<Pair<Int, T>>? = null

    val items: List<T> get() = rows
    val size: Int get() = rows.size
    val canAdd: Boolean get() = rows.size < max
    val canUndo: Boolean get() = undo != null

    /** Adds a row at the end. False (and nothing added) when the list is full. */
    fun add(item: T): Boolean {
        if (!canAdd) return false
        rows.add(item)
        return true
    }

    fun removeAt(index: Int): T? {
        if (index !in rows.indices) return null
        val item = rows.removeAt(index)
        undo = listOf(index to item)
        return item
    }

    fun clear() {
        if (rows.isEmpty()) return
        undo = rows.mapIndexed { i, item -> i to item }
        rows.clear()
    }

    /** Puts back what the last delete removed. Returns the rows put back (empty when there was nothing to undo). */
    fun undo(): List<T> {
        val back = undo ?: return emptyList()
        undo = null
        for ((index, item) in back) rows.add(index.coerceAtMost(rows.size), item)
        return back.map { it.second }
    }

    /** A new action after a delete: the delete can no longer be taken back. */
    fun forgetUndo() { undo = null }

    companion object {
        const val MAX_WAYPOINTS = 50
    }
}
