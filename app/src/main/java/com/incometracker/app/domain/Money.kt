package com.incometracker.app.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/** Amounts are stored as integer cents so totals stay exact; daily rates are derived [Double] yuan. */
object Money {
    const val MAX_CENTS = 100_000_000_000L
    private val symbols = DecimalFormatSymbols(Locale.US)

    /** Parses user input such as `12,000.5`; null when it is not a positive amount with at most 2 decimals. */
    fun parseCents(input: String): Long? = parse(input)?.takeIf { it > 0 }

    /** Like [parseCents] for an optional amount: blank and `0` both mean nothing. */
    fun parseOptionalCents(input: String): Long? = if (input.isBlank()) 0 else parse(input)

    private fun parse(input: String): Long? {
        val cleaned = input.trim().removePrefix("¥").replace(",", "").replace("，", "").trim()
        if (!cleaned.matches(Regex("""\d{1,10}(\.\d{0,2})?"""))) return null
        return BigDecimal(cleaned.removeSuffix(".")).movePointRight(2).toLong().takeIf { it <= MAX_CENTS }
    }

    /** Plain text for an input field, e.g. `12000` or `12000.55`. */
    fun toInput(cents: Long): String = BigDecimal.valueOf(cents, 2).let {
        if (cents % 100 == 0L) it.setScale(0).toPlainString() else it.toPlainString()
    }

    /** `¥12,000` for whole yuan, `¥12,000.55` otherwise. */
    fun format(cents: Long): String = if (cents % 100 == 0L) formatWhole(cents / 100.0) else formatExact(cents / 100.0)

    /** Always two decimals: `¥500.40`. */
    fun formatExact(yuan: Double): String = "¥" + formatNumber(yuan)

    /** Two decimals without the currency sign. */
    fun formatNumber(yuan: Double): String = decimalFormat("#,##0.00").format(yuan)

    /** Rounded to whole yuan: `¥500`. */
    fun formatWhole(yuan: Double): String = "¥" + decimalFormat("#,##0").format(yuan)

    private fun decimalFormat(pattern: String) =
        DecimalFormat(pattern, symbols).apply { roundingMode = RoundingMode.HALF_UP }
}

fun Long.centsToYuan(): Double = this / 100.0
