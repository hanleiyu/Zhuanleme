package com.incometracker.app.data

import com.incometracker.app.domain.AppData
import com.incometracker.app.domain.Job
import com.incometracker.app.domain.SampleData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate

class BackupTest {
    /** The example in the README. */
    private val example = javaClass.getResource("/backup-v5.json")!!.readText()

    private fun read(json: String) = Backup.read(json.encodeToByteArray())

    private fun errorOf(json: String): String = try {
        read(json)
        fail("accepted: $json")
        ""
    } catch (e: InvalidBackupException) {
        e.message
    }

    /** The error after changing one place of [example]. */
    private fun errorAfter(old: String, new: String): String {
        assertTrue(old, old in example)
        return errorOf(example.replaceFirst(old, new))
    }

    @Test
    fun `round trip keeps every field`() {
        for (data in listOf(SampleData.create(), SampleData.withSaturdays())) {
            assertEquals(data, Backup.read(Backup.write(data)))
        }
        assertEquals(AppData(), Backup.read(Backup.write(AppData())))
    }

    @Test
    fun `exported text is exactly the documented format`() {
        assertEquals(example, Backup.write(read(example)).decodeToString())
    }

    @Test
    fun `byte order mark is accepted`() {
        assertEquals(read(example), read("\uFEFF$example"))
    }

    @Test
    fun `legacy files are migrated without inventing anything`() {
        for (version in 1..2) {
            val data = read(javaClass.getResource("/income-v$version.json")!!.readText())
            assertEquals(2, data.jobs.size)
            assertTrue(data.jobs.flatMap { it.salaries }.all { it.housingFundCents == 0L })
            assertEquals(1000000L, data.jobs[0].salaries.first().netAmountCents)
            assertEquals(2 to 1, data.bonuses.size to data.severances.size)
        }
    }

    @Test
    fun `version 3 file is the same data without overtime or base salary`() {
        val data = read(javaClass.getResource("/backup-v3.json")!!.readText())
        assertEquals(AppData.CURRENT_VERSION, data.schemaVersion)
        val expected = read(example).let {
            it.copy(jobs = it.jobs.map { job -> job.copy(overtimeRules = emptyList(), baseSalaryPeriods = emptyList()) })
        }
        assertEquals(expected, data)
    }

    @Test
    fun `version 4 file is the same data without base salary`() {
        val data = read(javaClass.getResource("/backup-v4.json")!!.readText())
        assertEquals(AppData.CURRENT_VERSION, data.schemaVersion)
        val expected = read(example).let { it.copy(jobs = it.jobs.map { job -> job.copy(baseSalaryPeriods = emptyList()) }) }
        assertEquals(expected, data)
    }

    @Test
    fun `optional overtime fields have defaults`() {
        val rule = read(example.replace("\"endDate\": null,", "").replace(Regex(",\\s*\"skipHolidays\": true"), ""))
            .jobs.single().overtimeRules.single()
        assertEquals(null, rule.endDate)
        assertTrue(rule.skipHolidays)
        assertEquals(listOf(6), rule.daysOfWeek)
    }

    @Test
    fun `bad overtime rules`() {
        val where = "公司A的第 1 条加班规则"
        val days = Regex("\"daysOfWeek\": \\[[^]]*]")
        fun withDays(value: String) = errorOf(example.replace(days, "\"daysOfWeek\": $value"))
        assertEquals("$where：请至少选择一个加班的星期", withDays("[]"))
        for (day in listOf("0", "8", "-1")) assertEquals("$where：星期只能是 1 到 7", withDays("[6, $day]"))
        assertEquals("$where：星期不能重复", withDays("[6, 6]"))
        val unreadable = "第 1 份工作的第 1 条加班规则的内容格式不正确"
        for (bad in listOf("null", "6", "[\"六\"]", "[6.5]", "[null]")) assertEquals(bad, unreadable, withDays(bad))

        fun withStart(date: String) = errorAfter("\"2025-03-01\"", "\"$date\"")
        assertEquals("$where：开始日期不能早于入职日期", withStart("2025-01-01"))
        assertEquals("$where：开始日期不能晚于离职日期", withStart("2026-01-01"))
        assertEquals("第 1 份工作的第 1 条加班规则的日期或时间不正确", withStart("2025-02-29"))
        assertEquals("$where：结束日期不能早于开始日期", errorAfter("\"endDate\": null", "\"endDate\": \"2025-02-28\""))
        assertEquals("$where：结束日期不能晚于离职日期", errorAfter("\"endDate\": null", "\"endDate\": \"2026-01-01\""))

        val segments = Regex("\"segments\": \\[[^]]*]")
        fun withSegments(vararg spans: String) = errorOf(
            example.replace(
                segments,
                spans.joinToString(",", "\"segments\": [", "]") {
                    "{\"start\": \"${it.substringBefore("-")}\", \"end\": \"${it.substringAfter("-")}\"}"
                },
            ),
        )
        assertEquals("$where：请至少添加一个工作时段", withSegments())
        assertEquals("$where：工作时段不能重叠", withSegments("09:00-12:00", "11:00-13:00"))
        assertEquals("$where：工作时段要按时间先后排列", withSegments("13:00-18:00", "09:00-12:00"))
        assertEquals("$where：每个工作时段的结束时间要晚于开始时间", withSegments("22:00-01:00"))

        assertEquals("第 1 份工作的第 1 条加班规则缺少 segments", errorOf(example.replace(Regex("\"segments\": \\[[^]]*],"), "")))
        assertEquals("第 1 份工作的第 1 条加班规则缺少 id", errorAfter("\"id\": \"overtime-1\",", ""))
        assertEquals(unreadable, errorAfter("\"skipHolidays\": true", "\"skipHolidays\": true, \"rate\": 2"))
        assertEquals(unreadable, errorAfter("\"skipHolidays\": true", "\"skipHolidays\": null"))
        errorAfter("\"overtimeRules\": [", "\"overtimeRules\": null, \"x\": [")

        val job = read(example).jobs.single()
        val twice = AppData(jobs = listOf(job.copy(overtimeRules = job.overtimeRules + job.overtimeRules)))
        assertEquals("有公司A的加班规则的 id 重复", errorOf(Backup.write(twice).decodeToString()))
    }

    @Test
    fun `optional fields may be left out or null`() {
        fun variant(vararg changes: Pair<String, String>) =
            read(changes.fold(example) { text, (old, new) -> text.also { assertTrue(old, old in it) }.replace(old, new) })
        assertEquals("", variant("\"note\": \"离职补偿\"" to "\"note\": null").severances.single().note)
        assertEquals("", variant("\"title\": \"工程师\"" to "\"title\": null").jobs.single().title)
        assertEquals("", variant("\"title\": \"工程师\"," to "").jobs.single().title)
        assertEquals(null, variant("\"endDate\": \"2025-12-31\"" to "\"endDate\": null").jobs.single().endDate)
        assertEquals(0L, variant("\"housingFundCents\": 200000," to "").jobs.single().salaries.single().housingFundCents)
    }

    @Test
    fun `null in a required field is an error, never text or zero`() {
        val fields = listOf(
            "\"id\": \"job-a\"", "\"name\": \"公司A\"", "\"startDate\": \"2025-01-02\"", "\"start\": \"09:00\"",
            "\"month\": \"2025-01\"", "\"netAmountCents\": 1000000", "\"housingFundCents\": 200000",
            "\"isActual\": true", "\"jobId\": \"job-a\"", "\"amountCents\": 2480000", "\"afterJobId\": \"job-a\"",
        )
        for (field in fields) errorAfter(field, field.substringBefore(":") + ": null")
        for (list in listOf("jobs", "bonuses", "severances")) {
            assertEquals("备份缺少 $list 列表", errorOf("""{"schemaVersion":3,"jobs":[],"bonuses":[],"severances":[]}""".replace("\"$list\":[]", "\"$list\":null")))
        }
        errorAfter("\"workSegments\": [", "\"workSegments\": null, \"x\": [")
    }

    @Test
    fun `missing required field names the place`() {
        assertEquals("第 1 份工作缺少 name", errorAfter("\"name\": \"公司A\",", ""))
        assertEquals("第 1 份工作缺少 workSegments", errorAfter("workSegments", "segments"))
        assertEquals("第 1 份工作的第 1 条月薪缺少 netAmountCents", errorAfter("\"netAmountCents\": 1000000,", ""))
        assertEquals("第 1 笔奖金缺少 date", errorAfter("\"date\": \"2026-01-09\",", ""))
        assertEquals("备份缺少 bonuses 列表", errorAfter("\"bonuses\"", "\"bonus\""))
    }

    @Test
    fun `not a backup at all`() {
        val notJson = "文件内容不是有效的 JSON 文本，可能选错了文件"
        for (text in listOf("", "{", "hello world {", example.dropLast(5))) assertEquals(notJson, errorOf(text))
        val binary = byteArrayOf(0x89.toByte(), 0x50, 0xFF.toByte(), 0xFE.toByte())
        assertEquals(notJson, runCatching { Backup.read(binary) }.exceptionOrNull()?.message)
        for (text in listOf("[]", "null", "\"text\"", "12")) assertEquals("这不是赚了么的备份文件", errorOf(text))
        assertEquals("文件里没有版本号，不是赚了么的备份", errorOf("{}"))
    }

    @Test
    fun `unsupported schema versions`() {
        assertEquals("备份来自更新的版本（格式 6），请先更新应用", errorAfter("\"schemaVersion\": 5", "\"schemaVersion\": 6"))
        for (bad in listOf("0", "-1", "2", "null", "\"5\"", "5.5", "{}")) {
            assertEquals(bad, "备份的版本号无效", errorAfter("\"schemaVersion\": 5", "\"schemaVersion\": $bad"))
        }
    }

    @Test
    fun `bad dates and times`() {
        assertEquals("第 1 份工作的日期或时间不正确", errorAfter("2025-01-02", "2025-02-30"))
        assertEquals("第 1 份工作的日期或时间不正确", errorAfter("\"09:00\"", "\"25:00\""))
        assertEquals("第 1 份工作的第 1 条月薪的日期或时间不正确", errorAfter("\"2025-01\"", "\"2025-13\""))
        assertEquals("第 1 笔奖金的日期或时间不正确", errorAfter("2026-01-09", "2026/01/09"))
        assertEquals("公司A的离职日期早于入职日期", errorAfter("2025-12-31", "2024-12-31"))
        assertEquals("公司A 2026-01 的月薪超出任职日期", errorAfter("\"2025-01\"", "\"2026-01\""))
        // Years that would make day-by-day calculations endless or overflow.
        assertEquals("公司A的日期超出范围：+999999999-12-31", errorAfter("2025-12-31", "+999999999-12-31"))
        assertEquals("第 1 笔奖金的归属年份不正确", errorAfter("\"attributionYear\": 2025", "\"attributionYear\": 2000000000"))
    }

    @Test
    fun `bad amounts`() {
        assertEquals("公司A 2025-01 的月薪金额不能是负数", errorAfter("1000000", "-1"))
        assertEquals("公司A 2025-01 的月薪金额不能是负数", errorAfter("200000", "-1"))
        assertEquals("第 1 笔奖金金额不能是负数", errorAfter("2480000", "-2480000"))
        assertEquals("第 1 笔赔偿金金额不能是负数", errorAfter("3000000", "-1"))
        assertEquals("第 1 笔奖金金额过大", errorAfter("2480000", "${Long.MAX_VALUE}"))
        for (bad in listOf("NaN", "Infinity", "1.5", "1e400", "99999999999999999999", "\"很多\"", "true")) {
            errorAfter("2480000", bad)
        }
    }

    @Test
    fun `bad segments`() {
        assertEquals("公司A：工作时段不能重叠", errorAfter("\"13:00\"", "\"11:00\""))
        assertEquals("公司A：工作时段要按时间先后排列", errorAfter("\"start\": \"13:00\"", "\"start\": \"08:00\""))
        assertEquals("公司A：每个工作时段的结束时间要晚于开始时间", errorAfter("\"18:00\"", "\"13:00\""))
        val none = example.replace(Regex("\"workSegments\": \\[[^]]*]"), "\"workSegments\": []")
        assertEquals("公司A：请至少添加一个工作时段", errorOf(none))
    }

    @Test
    fun `broken references and duplicates`() {
        assertEquals("第 1 笔奖金对应的工作不存在", errorAfter("\"jobId\": \"job-a\"", "\"jobId\": \"job-x\""))
        assertEquals("第 1 笔赔偿金对应的工作不存在", errorAfter("\"afterJobId\": \"job-a\"", "\"afterJobId\": \"job-x\""))

        val job = read(example).jobs.single()
        fun errorOf(data: AppData) = errorOf(Backup.write(data).decodeToString())
        assertEquals("有工作的 id 重复", errorOf(AppData(jobs = listOf(job, job))))
        assertEquals("公司A有重复月份的月薪", errorOf(AppData(jobs = listOf(job.copy(salaries = job.salaries + job.salaries)))))
        assertEquals("第 1 份工作没有公司名称", errorOf(AppData(jobs = listOf(Job("n", " ", "", LocalDate.of(2025, 1, 2))))))
    }

    @Test
    fun `misspelt field is refused instead of being ignored`() {
        assertEquals("第 1 份工作的第 1 条月薪的内容格式不正确", errorAfter("housingFundCents", "housingFund"))
        assertEquals("第 1 份工作的内容格式不正确", errorAfter("baseSalaryPeriods", "baseSalaries"))
        assertEquals(
            "第 1 份工作的第 1 条底薪的内容格式不正确",
            errorAfter("\"amountCents\": 1200000", "\"amountCents\": 1200000, \"note\": \"x\""),
        )
    }

    @Test
    fun `bad base salary periods`() {
        val where = "公司A 2025-01 的底薪"
        assertEquals("$where：请填写底薪金额", errorAfter("1200000", "0"))
        assertEquals("${where}金额不能是负数", errorAfter("1200000", "-1"))
        assertEquals(
            "公司A 2024-12 的底薪：起始月份超出任职日期",
            errorAfter("\"startMonth\": \"2025-01\"", "\"startMonth\": \"2024-12\""),
        )
        assertEquals("第 1 份工作的第 1 条底薪缺少 amountCents", errorAfter(",\n          \"amountCents\": 1200000", ""))
        val job = read(example).jobs.single()
        val twice = AppData(jobs = listOf(job.copy(baseSalaryPeriods = job.baseSalaryPeriods + job.baseSalaryPeriods)))
        assertEquals("公司A有重复起始月份的底薪", errorOf(Backup.write(twice).decodeToString()))
    }
}
