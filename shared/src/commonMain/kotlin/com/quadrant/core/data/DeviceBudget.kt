package com.quadrant.core.data

/**
 * What a device can comfortably carry (2026-11-29, the user: "make sure the app isn't super demanding
 * on computers and phones ... usable below a certain limit"). Below these lines Quado stays fully
 * usable, it just stops doing the heavy things on its own: no model loaded unasked and minimal motion to
 * start with.
 */
object DeviceBudget {
    /** A phone under 4 GB of memory, or a computer under 8 GB, or two cores or fewer. */
    fun light(totalRamMb: Long, cores: Int, phone: Boolean): Boolean =
        cores in 1..2 || totalRamMb in 1 until (if (phone) 4_096L else 8_192L)

    /** Enough memory to load Quado's model without being asked (it takes about 1 GB while it runs). */
    fun modelUnasked(totalRamMb: Long, phone: Boolean): Boolean = totalRamMb <= 0 || totalRamMb >= (if (phone) 6_000L else 8_192L)
}
