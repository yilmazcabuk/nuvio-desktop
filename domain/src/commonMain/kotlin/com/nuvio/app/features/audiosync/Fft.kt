package com.nuvio.app.features.audiosync

import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Iterative in-place radix-2 complex FFT with precomputed twiddles and bit-reversal table. */
class Fft(val size: Int) {
    private val cosTable: DoubleArray
    private val sinTable: DoubleArray
    private val bitReversed: IntArray

    init {
        require(size >= 2 && size and (size - 1) == 0) { "FFT size must be a power of two: $size" }
        cosTable = DoubleArray(size / 2) { cos(2.0 * PI * it / size) }
        sinTable = DoubleArray(size / 2) { sin(2.0 * PI * it / size) }
        val bits = size.countTrailingZeroBits()
        bitReversed = IntArray(size) { index ->
            var reversed = 0
            var value = index
            repeat(bits) {
                reversed = (reversed shl 1) or (value and 1)
                value = value ushr 1
            }
            reversed
        }
    }

    /** Forward transform (e^{-i...}) when [inverse] is false. The inverse is unnormalized. */
    fun transform(re: DoubleArray, im: DoubleArray, inverse: Boolean = false) {
        for (i in 0 until size) {
            val j = bitReversed[i]
            if (j > i) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        val sign = if (inverse) 1.0 else -1.0
        var half = 1
        while (half < size) {
            val step = size / (half * 2)
            var start = 0
            while (start < size) {
                var k = 0
                for (j in start until start + half) {
                    val wr = cosTable[k]
                    val wi = sign * sinTable[k]
                    val l = j + half
                    val xr = re[l] * wr - im[l] * wi
                    val xi = re[l] * wi + im[l] * wr
                    re[l] = re[j] - xr
                    im[l] = im[j] - xi
                    re[j] += xr
                    im[j] += xi
                    k += step
                }
                start += half * 2
            }
            half *= 2
        }
    }

    @OptIn(ExperimentalAtomicApi::class)
    companion object {
        private const val CACHED_SIZES = 4

        // The tables never change, so transforms of one size share them instead of rebuilding
        // 1.5 MB of them on every alignment pass (every few seconds while searching).
        private class Entry(val size: Int) {
            // Publish the slot first so simultaneous searches build its tables just once.
            val transform by lazy { Fft(size) }
        }

        private val cache = AtomicReference<List<Entry>>(emptyList())

        /** Most recently used first. Readers only see complete, immutable tables. */
        fun of(size: Int): Fft {
            var snapshot = cache.load()
            while (true) {
                val existing = snapshot.firstOrNull { it.size == size }
                if (existing != null && existing === snapshot.first()) return existing.transform
                val entry = existing ?: Entry(size)
                val next = listOf(entry) + snapshot.filterNot { it.size == size }.take(CACHED_SIZES - 1)
                if (cache.compareAndSet(snapshot, next)) return entry.transform
                snapshot = cache.load()
            }
        }

        fun sizeFor(minimum: Int): Int {
            var n = 2
            while (n < minimum) n = n shl 1
            return n
        }
    }
}
