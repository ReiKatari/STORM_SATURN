package com.stormsaturn.emulator.extensions

fun <T> MutableList<T>.removeFirst(predicate: (T) -> Boolean): T? {
    val itemIndex = indexOfFirst(predicate)
    return if (itemIndex >= 0) {
        removeAt(itemIndex)
    } else {
        null
    }
}