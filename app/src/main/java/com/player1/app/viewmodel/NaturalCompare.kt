package com.player1.app.viewmodel

/**
 * Allocation-free natural-order comparison. Digit runs compare by numeric value (leading zeros
 * ignored, arbitrary length); everything else compares case-insensitively per character.
 */
internal fun naturalCompare(a: String, b: String): Int {
    var i = 0
    var j = 0
    val la = a.length
    val lb = b.length
    while (i < la && j < lb) {
        val ca = a[i]
        val cb = b[j]
        if (ca.isAsciiDigit() && cb.isAsciiDigit()) {
            // Skip leading zeros
            var si = i
            while (si < la && a[si] == '0') si++
            var sj = j
            while (sj < lb && b[sj] == '0') sj++
            var ei = si
            while (ei < la && a[ei].isAsciiDigit()) ei++
            var ej = sj
            while (ej < lb && b[ej].isAsciiDigit()) ej++
            val lenA = ei - si
            val lenB = ej - sj
            if (lenA != lenB) return lenA.compareTo(lenB)
            var k = 0
            while (k < lenA) {
                val d = a[si + k].compareTo(b[sj + k])
                if (d != 0) return d
                k++
            }
            i = ei
            j = ej
        } else {
            if (ca != cb) {
                val d = ca.lowercaseChar().compareTo(cb.lowercaseChar())
                if (d != 0) return d
            }
            i++
            j++
        }
    }
    // Shorter remaining tail sorts first
    return (la - i).compareTo(lb - j)
}

private fun Char.isAsciiDigit() = this in '0'..'9'
