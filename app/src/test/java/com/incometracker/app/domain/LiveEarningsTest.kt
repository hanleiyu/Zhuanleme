package com.incometracker.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.time.LocalTime

class LiveEarningsTest {
    private val twoSegments = SampleData.segments("09:30-12:00", "13:30-18:00")
    private val threeSegments = SampleData.segments("09:00-12:00", "13:00-17:00", "18:00-19:00")

    private fun hoursAt(time: String, segments: List<WorkSegment> = threeSegments) =
        LiveEarnings.progress(segments, LocalTime.parse(time)).workedHours

    private fun statusAt(time: String) = LiveEarnings.status(threeSegments, LocalTime.parse(time))

    @Test
    fun `daily hours come from the segments`() {
        assertEquals(8.0, threeSegments.totalHours, 0.0)
        assertEquals(7.0, twoSegments.totalHours, 0.0)
        assertEquals(8.0, WorkSegment.DEFAULT.totalHours, 0.0)
        assertEquals(0.0, emptyList<WorkSegment>().totalHours, 0.0)
    }

    @Test
    fun `three-segment day accrues inside segments only`() {
        val expected = mapOf(
            "00:00" to 0.0,
            "08:59:59" to 0.0,
            "09:00" to 0.0,
            "10:00" to 1.0,
            "12:00" to 3.0,
            "12:30" to 3.0, // lunch
            "13:00" to 3.0,
            "14:30" to 4.5,
            "17:00" to 7.0,
            "17:45" to 7.0, // dinner
            "18:00" to 7.0,
            "18:30" to 7.5,
            "19:00" to 8.0,
            "23:59:59" to 8.0,
        )
        expected.forEach { (time, hours) -> assertEquals(time, hours, hoursAt(time), 1e-9) }
    }

    @Test
    fun `two-segment day`() {
        val expected = mapOf("09:30" to 0.0, "12:00" to 2.5, "13:29" to 2.5, "15:30" to 4.5, "18:00" to 7.0)
        expected.forEach { (time, hours) -> assertEquals(time, hours, hoursAt(time, twoSegments), 1e-9) }
    }

    @Test
    fun `earned amount follows the progress`() {
        fun earned(time: String) = LiveEarnings.earned(800.0, threeSegments, LocalTime.parse(time))
        assertEquals(0.0, earned("08:00"), 0.0)
        assertEquals(300.0, earned("12:00"), 1e-9)
        assertEquals(earned("12:00"), earned("12:59:59"), 0.0)
        assertEquals(700.0, earned("17:30"), 1e-9)
        assertEquals(800.0, earned("19:00"), 0.0)
        assertEquals(800.0, earned("22:00"), 0.0)
        assertEquals(800.0 / 28800, earned("13:00:01") - earned("13:00:00"), 1e-9)
    }

    @Test
    fun `status at and around every boundary`() {
        val (morning, afternoon, evening) = threeSegments
        val expected = mapOf(
            "08:59:59" to WorkStatus.NotStarted,
            "09:00" to WorkStatus.Working(morning),
            "11:59:59" to WorkStatus.Working(morning),
            "12:00" to WorkStatus.OnBreak(LocalTime.of(13, 0)),
            "12:59:59" to WorkStatus.OnBreak(LocalTime.of(13, 0)),
            "13:00" to WorkStatus.Working(afternoon),
            "17:00" to WorkStatus.OnBreak(LocalTime.of(18, 0)),
            "18:00" to WorkStatus.Working(evening),
            "18:59:59" to WorkStatus.Working(evening),
            "19:00" to WorkStatus.Finished,
        )
        assertEquals(expected, expected.mapValues { statusAt(it.key) })
    }

    @Test
    fun `touching segments have no break between them`() {
        val touching = SampleData.segments("09:00-12:00", "12:00-18:00")
        assertNull(Validation.segments(touching))
        assertEquals(WorkStatus.Working(touching[1]), LiveEarnings.status(touching, LocalTime.NOON))
        assertEquals(9.0, touching.totalHours, 0.0)
    }

    @Test
    fun `segment validation`() {
        assertNull(Validation.segments(threeSegments))
        assertNull(Validation.segments(twoSegments))
        assertNotNull(Validation.segments(emptyList()))
        assertNotNull(Validation.segments(SampleData.segments("12:00-10:00")))
        assertNotNull(Validation.segments(SampleData.segments("10:00-10:00")))
        assertEquals("工作时段不能重叠", Validation.segments(SampleData.segments("10:00-12:00", "11:59-14:00")))
        assertEquals("工作时段要按时间先后排列", Validation.segments(SampleData.segments("14:00-18:00", "10:00-12:00")))
    }
}
