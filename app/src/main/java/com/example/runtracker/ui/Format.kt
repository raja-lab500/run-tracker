package com.example.runtracker.ui

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Small text helpers shared by the screens. */
object Fmt {
    fun number(value: Double, decimals: Int = 1): String =
        String.format(Locale.getDefault(), "%.${decimals}f", value)

    fun runDate(ms: Long): String = SimpleDateFormat("EEE d MMM, HH:mm", Locale.getDefault()).format(Date(ms))

    fun shortDate(ms: Long): String = SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(ms))

    fun greeting(hour: Int): String = when (hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        in 17..21 -> "Good evening"
        else -> "Hello"
    }
}
