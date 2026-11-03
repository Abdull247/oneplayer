package com.player1.app.vault

object SpacePolicy {
    const val DEFAULT_MARGIN_BYTES = 256L * 1024 * 1024

    /** True when a file of [size] bytes can be written with at least [margin] bytes left free. */
    fun fits(size: Long, free: Long, margin: Long = DEFAULT_MARGIN_BYTES): Boolean = size >= 0 && free - margin >= size
}
