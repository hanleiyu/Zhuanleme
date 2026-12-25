package com.incometracker.app.domain

import java.time.LocalDate
import java.time.YearMonth

object Payday {
    private const val PAY_DAY_OF_MONTH = 5

    /** Salary earned in [month] arrives on the 5th of the next month, or the last workday before it. */
    fun forEarnedMonth(month: YearMonth): LocalDate =
        generateSequence(month.plusMonths(1).atDay(PAY_DAY_OF_MONTH)) { it.minusDays(1) }
            .first(ChinaWorkCalendar::isWorkday)
}
