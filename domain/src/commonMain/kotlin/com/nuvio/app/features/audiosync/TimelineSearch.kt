package com.nuvio.app.features.audiosync

fun LongArray.binarySearchCompat(key: Long): Int {
    var low = 0
    var high = size - 1
    while (low <= high) {
        val mid = (low + high) ushr 1
        val value = this[mid]
        when {
            value < key -> low = mid + 1
            value > key -> high = mid - 1
            else -> return mid
        }
    }
    return -(low + 1)
}
