package io.github.timefreak7.fileforge.core

/** The organiser's page moves and splits, on any list so they can be tested without a screen. */
object PageOrder {
    /** Moves every selected item one step, keeping selected neighbours together. */
    fun <T> move(items: MutableList<T>, earlier: Boolean, selected: (T) -> Boolean) {
        val indices = if (earlier) 1 until items.size else (items.size - 2 downTo 0)
        for (i in indices) {
            val j = if (earlier) i - 1 else i + 1
            if (selected(items[i]) && !selected(items[j])) {
                val item = items[i]
                items[i] = items[j]
                items[j] = item
            }
        }
    }

    /** Groups for a split: a new one starts at each selected item (the first item always starts one). */
    fun <T> splitBefore(items: List<T>, selected: (T) -> Boolean): List<List<T>> {
        val parts = mutableListOf<MutableList<T>>()
        items.forEachIndexed { i, item ->
            if (i == 0 || selected(item)) parts += mutableListOf<T>()
            parts.last() += item
        }
        return parts
    }
}
