package com.quadrant.core.time

import kotlinx.datetime.DayOfWeek
import platform.Foundation.NSCalendar

/** NSCalendar counts Sunday as 1 … Saturday as 7. */
actual fun localeFirstDayOfWeek(): DayOfWeek =
    DayOfWeek(((NSCalendar.currentCalendar.firstWeekday.toInt() + 5) % 7) + 1)

private fun ummAlQura(): platform.Foundation.NSCalendar =
    platform.Foundation.NSCalendar(calendarIdentifier = platform.Foundation.NSCalendarIdentifierIslamicUmmAlQura)

private fun gregorian(): platform.Foundation.NSCalendar =
    platform.Foundation.NSCalendar(calendarIdentifier = platform.Foundation.NSCalendarIdentifierGregorian)

actual fun hijriYearOf(date: kotlinx.datetime.LocalDate): Int {
    val parts = platform.Foundation.NSDateComponents().apply {
        year = date.year.toLong(); month = date.month.ordinal.toLong() + 1; day = date.day.toLong(); hour = 12
    }
    val nsDate = gregorian().dateFromComponents(parts) ?: return 0
    return ummAlQura().component(platform.Foundation.NSCalendarUnitYear, fromDate = nsDate).toInt()
}

actual fun hijriToGregorian(year: Int, month: Int, day: Int): kotlinx.datetime.LocalDate? {
    val cal = ummAlQura()
    val parts = platform.Foundation.NSDateComponents().apply {
        this.year = year.toLong(); this.month = month.toLong(); this.day = day.toLong(); hour = 12
    }
    val nsDate = cal.dateFromComponents(parts) ?: return null
    // Foundation rolls an impossible day (the 30th of a 29 day month) into the next month: refuse it.
    val back = cal.components(platform.Foundation.NSCalendarUnitYear or platform.Foundation.NSCalendarUnitMonth or platform.Foundation.NSCalendarUnitDay, fromDate = nsDate)
    if (back.year.toInt() != year || back.month.toInt() != month || back.day.toInt() != day) return null
    val g = gregorian().components(platform.Foundation.NSCalendarUnitYear or platform.Foundation.NSCalendarUnitMonth or platform.Foundation.NSCalendarUnitDay, fromDate = nsDate)
    return kotlinx.datetime.LocalDate(g.year.toInt(), g.month.toInt(), g.day.toInt())
}
