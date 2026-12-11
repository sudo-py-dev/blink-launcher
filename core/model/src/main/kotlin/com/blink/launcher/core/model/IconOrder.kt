package com.blink.launcher.core.model

/** Ordered icon keys shared by dock placement and drawer rearrangement. */
object IconOrder {
    /** Moves an existing key or inserts a new one. A full row rejects new keys without losing any. */
    fun place(
        keys: List<String>,
        key: String,
        index: Int,
        capacity: Int = Int.MAX_VALUE,
    ): List<String>? {
        val remaining = keys.filterNot { it == key }
        if (remaining.size >= capacity) return null
        return remaining.toMutableList().apply { add(index.coerceIn(0, size), key) }
    }
}
