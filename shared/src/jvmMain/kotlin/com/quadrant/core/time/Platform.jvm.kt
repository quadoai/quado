package com.quadrant.core.time

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.toKotlinDayOfWeek
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinLocalDate

actual fun localeFirstDayOfWeek(): DayOfWeek =
    java.time.temporal.WeekFields.of(java.util.Locale.getDefault()).firstDayOfWeek.toKotlinDayOfWeek()

actual fun hijriYearOf(date: kotlinx.datetime.LocalDate): Int =
    java.time.chrono.HijrahDate.from(date.toJavaLocalDate()).get(java.time.temporal.ChronoField.YEAR)

actual fun hijriToGregorian(year: Int, month: Int, day: Int): kotlinx.datetime.LocalDate? = runCatching {
    java.time.LocalDate.from(java.time.chrono.HijrahChronology.INSTANCE.date(year, month, day)).toKotlinLocalDate()
}.getOrNull()
