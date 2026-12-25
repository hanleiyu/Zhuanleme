package com.incometracker.app.data

import com.incometracker.app.domain.AppData
import com.incometracker.app.domain.SalaryRecord
import com.incometracker.app.domain.SampleData
import com.incometracker.app.domain.deleteJob
import com.incometracker.app.domain.upsertSalary
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.time.LocalDate
import java.time.YearMonth

class IncomeRepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file get() = File(folder.root, "income.json")

    private suspend fun open() = IncomeRepository(file).apply { load() }

    /** Files with the layout versions 1.0.0 and 1.1.x wrote. */
    private fun legacy(version: Int) = javaClass.getResource("/income-v$version.json")!!.readText()

    @Test
    fun `first launch starts empty`() = runTest {
        val repository = IncomeRepository(file)
        assertNull(repository.data.value)
        repository.load()
        assertEquals(AppData(), repository.data.value)
        val expected = """
            {
              "schemaVersion": 5,
              "jobs": [],
              "bonuses": [],
              "severances": []
            }
        """.trimIndent()
        assertEquals(expected, file.readText())
    }

    @Test
    fun `edits survive a restart`() = runTest {
        val record = SalaryRecord(YearMonth.of(2026, 12), 2150000, 450000, paidDate = LocalDate.of(2027, 1, 4))
        open().update { SampleData.create().upsertSalary(SampleData.B, record).deleteJob(SampleData.A) }
        assertEquals(record, open().data.value!!.jobs.single().salaryRecord(record.month))
    }

    @Test
    fun `cleared data stays empty after a restart`() = runTest {
        open().update { SampleData.create() }
        open().update { AppData() }
        assertEquals(AppData(), open().data.value)
    }

    @Test
    fun `unreadable file is kept aside`() = runTest {
        for (broken in listOf("{ broken", "{\"version\": 2, \"jobs\": [{\"salaries\": [{}]}]}", "[]")) {
            file.writeText(broken)
            assertEquals(AppData(), open().data.value)
            val backup = folder.root.listFiles()!!.single { ".corrupt-" in it.name }
            assertEquals(broken, backup.readText())
            backup.delete()
        }
    }

    @Test
    fun `version 1 file keeps every record and splits the day at lunch`() = runTest {
        file.writeText(legacy(1))
        val (a, b) = open().data.value!!.jobs
        assertEquals(SampleData.segments("09:00-12:00", "13:00-18:00"), a.segments)
        assertEquals(SampleData.segments("10:00-12:30", "14:00-19:30"), b.segments)

        file.writeText(legacy(2))
        val versionTwo = open().data.value!!
        file.writeText(legacy(1))
        val migrated = open().data.value!!
        assertEquals(versionTwo.jobs.map { it.copy(segments = emptyList()) }, migrated.jobs.map { it.copy(segments = emptyList()) })
        assertEquals(versionTwo.bonuses to versionTwo.severances, migrated.bonuses to migrated.severances)
    }

    @Test
    fun `version 2 salaries become net amounts without a housing fund`() = runTest {
        file.writeText(legacy(2))
        val data = open().data.value!!
        assertEquals(AppData.CURRENT_VERSION, data.schemaVersion)
        assertEquals(SampleData.segments("09:30-12:00", "13:30-18:00"), data.jobs[0].segments)
        assertEquals(
            listOf(
                SalaryRecord(YearMonth.of(2025, 1), 1000000, 0),
                SalaryRecord(YearMonth.of(2025, 2), 1050050, 0, paidDate = LocalDate.of(2025, 3, 4)),
            ),
            data.jobs[0].salaries,
        )
        assertEquals(SalaryRecord(YearMonth.of(2026, 4), 2000000, 0, isActual = false), data.jobs[1].salaries.last())
        assertEquals(2025, data.bonuses.last().attributionYear)
        assertEquals(4000000L, data.severances.single().amountCents)
    }

    @Test
    fun `version 3 file has no overtime and is saved as version 5`() = runTest {
        file.writeText(javaClass.getResource("/backup-v3.json")!!.readText())
        val repository = open()
        assertEquals(AppData.CURRENT_VERSION, repository.data.value!!.schemaVersion)
        assertTrue(repository.data.value!!.jobs.single().overtimeRules.isEmpty())
        assertTrue(repository.data.value!!.jobs.single().baseSalaryPeriods.isEmpty())
        repository.update { it }
        assertTrue("\"schemaVersion\": 5" in file.readText())
        assertTrue("\"overtimeRules\": []" in file.readText())
        assertTrue("\"baseSalaryPeriods\": []" in file.readText())
        assertEquals(repository.data.value, open().data.value)
    }

    @Test
    fun `migrated file is saved in the new format`() = runTest {
        for (version in 1..2) {
            file.writeText(legacy(version))
            val repository = open()
            repository.update { it.deleteJob("job-a") }
            val stored = file.readText()
            assertTrue("\"schemaVersion\": 5" in stored)
            listOf("\"version\"", "workHours", "\"segments\"").forEach { assertFalse(it, it in stored) }
            assertEquals(repository.data.value, open().data.value)
        }
    }

    @Test
    fun `old lunch breaks become segments`() = runTest {
        suspend fun migrate(start: String, end: String, lunchStart: String, lunchEnd: String): String {
            file.writeText(
                """{"version":1,"jobs":[{"id":"a","name":"a","title":"","startDate":"2026-01-01","workHours":
                {"start":"$start","end":"$end","lunchStart":"$lunchStart","lunchEnd":"$lunchEnd"}}]}""",
            )
            return open().data.value!!.jobs.single().segments.joinToString(" ")
        }
        assertEquals("10:00-12:30 13:30-19:00", migrate("10:00", "19:00", "12:30", "13:30"))
        assertEquals("10:00-20:00", migrate("10:00", "20:00", "12:00", "12:00")) // no lunch break
        assertEquals("14:00-18:00", migrate("14:00", "18:00", "12:00", "13:00")) // lunch before work
        assertEquals("13:00-18:00", migrate("12:30", "18:00", "12:00", "13:00")) // starts during lunch
    }

    // region Documents

    @Test
    fun `export is the stored file and reads back as the same data`() = runTest {
        val repository = open().apply { update { SampleData.create() } }
        val document = ByteArrayOutputStream()
        repository.exportTo { document }
        assertArrayEquals(file.readBytes(), document.toByteArray())
        assertEquals(SampleData.create(), repository.readBackup { document.toByteArray().inputStream() })
    }

    @Test
    fun `any failure of the document provider is an IOException`() = runTest {
        val repository = open()
        val failures = listOf<() -> Nothing?>({ null }, { throw SecurityException() }, { throw IllegalStateException() })
        for (failure in failures) {
            assertTrue(runCatching { repository.exportTo(failure) }.exceptionOrNull() is IOException)
            assertTrue(runCatching { repository.readBackup(failure) }.exceptionOrNull() is IOException)
        }
    }

    @Test
    fun `huge file is refused without reading all of it`() = runTest {
        val endless = object : InputStream() {
            override fun read() = ' '.code
        }
        val error = runCatching { open().readBackup { endless } }.exceptionOrNull()
        assertTrue(error is InvalidBackupException)
    }

    // endregion
}
