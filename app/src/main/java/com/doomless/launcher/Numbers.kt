package com.doomless.launcher

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

/** Adds up Prasanna's days. A day nobody reported stays unknown: it never counts as zero. */
object Numbers {
    fun sum(days: List<Day>, key: String, from: LocalDate, to: LocalDate): Double? =
        days.filter { it.date in from..to }.mapNotNull { it.values[key] }.takeIf { it.isNotEmpty() }?.sum()
    /** For totals like followers: the newest one known by that day. */
    fun latest(days: List<Day>, key: String, by: LocalDate): Double? = days.filter { it.date <= by }.lastOrNull { key in it.values }?.values?.get(key)
    fun change(a: Double?, b: Double?): Int? = if (a == null || b == null || b == 0.0) null else ((a - b) / abs(b) * 100).roundToInt()

    /** Sales so far this month against where the target says they should be by now. */
    fun monthLight(sales: Double?, target: Double?, today: LocalDate): String {
        if (sales == null || target == null || target <= 0) return "none"
        val r = sales / (target * today.dayOfMonth / today.lengthOfMonth())
        return if (r >= 0.95) "green" else if (r >= 0.75) "amber" else "red"
    }
}
