package com.tether.app.protocol.i18n

import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * Displayed dates and times. Portuguese order (day before month, year last, 24-hour clock) is not the
 * English pattern with other names, so the pattern is chosen here by the app's language. English stays
 * the literal each call site writes. Nothing is cached: a language change applies to the next call.
 * Wire and parsed formats do not come through here.
 */

/** The shapes of date the app shows, each with its Portuguese pattern. */
enum class DateKind(internal val pt: String) {
    Time("HH:mm"),
    TimeSeconds("HH:mm:ss"),
    TimeZoneName("HH:mm z"),
    WeekdayTimeZoneName("EEE, HH:mm z"),
    DayMonth("d 'de' MMM"),
    DayMonthYear("d 'de' MMM 'de' yyyy"),
    DayMonthTime("d 'de' MMM, HH:mm"),
    DayMonthYearTime("d 'de' MMM 'de' yyyy, HH:mm"),
    DayMonthYearTimeSeconds("d 'de' MMM 'de' yyyy, HH:mm:ss"),
    WeekdayDayMonthTime("EEE, d 'de' MMM, HH:mm"),
    WeekdayDayMonthTimeZoneName("EEE, d 'de' MMM, HH:mm z"),
    NumericDateTime("dd/MM/yyyy, HH:mm"),
    NumericDateTimeSeconds("dd/MM/yyyy, HH:mm:ss"),
}

/** The Portuguese pattern of [kind]; null in English, where the call site keeps its own form. */
fun portugueseDatePattern(kind: DateKind): String? = if (I18n.current == I18n.PT_BR) kind.pt else null

/** [english] in English, else the Portuguese pattern of [kind]. */
fun datePattern(kind: DateKind, english: String): String = portugueseDatePattern(kind) ?: english

/** [datePattern] in the displayed locale; English keeps [locale]. */
fun dateFormatter(kind: DateKind, english: String, locale: Locale): DateTimeFormatter =
    DateTimeFormatter.ofPattern(datePattern(kind, english), I18n.locale(locale))

/** The "MM-DD" of a "yyyy-MM-dd" day, for a chart axis; "DD/MM" in Portuguese. */
fun axisDay(day: String): String {
    val monthDay = day.drop(5)
    if (I18n.current != I18n.PT_BR || monthDay.length != 5) return monthDay
    return "${monthDay.takeLast(2)}/${monthDay.take(2)}"
}
