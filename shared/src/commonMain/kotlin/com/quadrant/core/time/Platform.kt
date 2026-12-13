package com.quadrant.core.time

import kotlinx.datetime.DayOfWeek

/** The first day of the week where this device lives (Monday in most places, Sunday in the US). */
expect fun localeFirstDayOfWeek(): DayOfWeek

/** The Umm al-Qura Hijri year that [date] falls in. */
expect fun hijriYearOf(date: kotlinx.datetime.LocalDate): Int

/** A Umm al-Qura Hijri date as a Gregorian one, or null when the calendar has no such day. */
expect fun hijriToGregorian(year: Int, month: Int, day: Int): kotlinx.datetime.LocalDate?
