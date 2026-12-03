package com.james.wishtap

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * InstantHelper — one-tap date/time insertions ("Instan").
 *
 * [value] formats the current date/time for the given item id using
 * the locale for [lang] ("id" | "en" | "ar"). Returns "" on failure.
 */
object InstantHelper {

    val ITEMS: List<Pair<String, String>> = listOf(
        "today" to "Today",
        "date" to "Date",
        "jam" to "Jam",
        "datetime" to "Tanggal + Jam",
        "datenum" to "Tanggal Angka",
        "jamdetik" to "Jam Lengkap",
        "hari" to "Hari",
        "besok" to "Besok",
        "kemarin" to "Kemarin",
        "bulan" to "Bulan & Tahun"
    )

    private fun localeFor(lang: String): Locale = when (lang) {
        "en" -> Locale.US
        "ar" -> Locale("ar", "EG")
        else -> Locale("id", "ID")
    }

    fun value(id: String, lang: String): String {
        return try {
            val locale = localeFor(lang)
            val now = Date()
            val cal = Calendar.getInstance()
            fun fmt(pattern: String, date: Date = now): String =
                SimpleDateFormat(pattern, locale).format(date)

            when (id) {
                "today" -> fmt("EEEE, d MMMM yyyy")
                "date" -> fmt("d MMMM yyyy")
                "jam" -> fmt("HH:mm")
                "datetime" -> fmt("EEEE, d MMMM yyyy, HH:mm")
                "datenum" -> fmt("dd/MM/yyyy")
                "jamdetik" -> fmt("HH:mm:ss")
                "hari" -> fmt("EEEE")
                "besok" -> {
                    cal.time = now
                    cal.add(Calendar.DAY_OF_YEAR, 1)
                    fmt("EEEE, d MMMM yyyy", cal.time)
                }
                "kemarin" -> {
                    cal.time = now
                    cal.add(Calendar.DAY_OF_YEAR, -1)
                    fmt("EEEE, d MMMM yyyy", cal.time)
                }
                "bulan" -> fmt("MMMM yyyy")
                else -> ""
            }
        } catch (_: Exception) {
            ""
        }
    }
}
