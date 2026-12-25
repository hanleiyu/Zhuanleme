package com.incometracker.app.data

import com.incometracker.app.domain.AppData
import com.incometracker.app.domain.BaseSalaryPeriod
import com.incometracker.app.domain.Bonus
import com.incometracker.app.domain.Job
import com.incometracker.app.domain.Money
import com.incometracker.app.domain.OvertimeRule
import com.incometracker.app.domain.SalaryRecord
import com.incometracker.app.domain.Severance
import com.incometracker.app.domain.Validation
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.MissingFieldException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import java.nio.charset.CharacterCodingException
import java.time.DateTimeException
import java.time.LocalDate

/** The file cannot be imported; [message] says why, in words for the user. */
class InvalidBackupException(override val message: String) : Exception(message)

/** The one JSON format, used for both the app's own storage and exported files. */
@OptIn(ExperimentalSerializationApi::class)
internal val StorageJson = Json {
    prettyPrint = true
    prettyPrintIndent = "  "
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/**
 * Reads a file chosen by the user. Unlike the app's own storage it can be anything, so nothing is
 * guessed: whatever is missing, null, unknown or inconsistent rejects the whole file.
 */
internal object Backup {
    const val MAX_BYTES = 10 * 1024 * 1024

    /** What the app's own date pickers offer; also keeps day-by-day calculations finite. */
    private val YEARS = 1900..2100

    /** Unknown keys are refused: a misspelt amount would otherwise silently count as 0. */
    private val strict = Json(StorageJson) { ignoreUnknownKeys = false }

    fun write(data: AppData): ByteArray = StorageJson.encodeToString(AppData.serializer(), data).encodeToByteArray()

    fun read(bytes: ByteArray): AppData {
        val root = parse(bytes) as? JsonObject ?: reject("这不是赚了么的备份文件")
        checkVersion(root)
        for (key in listOf("jobs", "bonuses", "severances")) {
            if (root[key] !is JsonArray) reject("备份缺少 $key 列表")
        }
        val current = decode("备份") { StoredDataMigration.migrate(root) } as JsonObject
        val data = AppData(
            jobs = current.items("jobs").mapIndexed { i, job -> readJob("第 ${i + 1} 份工作", job) },
            bonuses = current.items("bonuses").mapIndexed { i, item ->
                readItem("第 ${i + 1} 笔奖金", Bonus.serializer(), item.withoutNull("note"))
            },
            severances = current.items("severances").mapIndexed { i, item ->
                readItem("第 ${i + 1} 笔赔偿金", Severance.serializer(), item.withoutNull("note"))
            },
        )
        check(data)
        return data
    }

    private fun parse(bytes: ByteArray): JsonElement = try {
        strict.parseToJsonElement(bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF"))
    } catch (_: CharacterCodingException) {
        reject("文件内容不是有效的 JSON 文本，可能选错了文件")
    } catch (_: SerializationException) {
        reject("文件内容不是有效的 JSON 文本，可能选错了文件")
    }

    private fun checkVersion(root: JsonObject) {
        // Versions 1 and 2 called it `version`.
        val stored = root["schemaVersion"] ?: root["version"] ?: reject("文件里没有版本号，不是赚了么的备份")
        val version = (stored as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
        when {
            version == null || version < 1 -> reject("备份的版本号无效")
            version > AppData.CURRENT_VERSION -> reject("备份来自更新的版本（格式 $version），请先更新应用")
            ("schemaVersion" in root) != (version >= 3) -> reject("备份的版本号无效")
        }
    }

    // region Decoding, item by item so that an error can say where it is

    private fun JsonObject.items(key: String): JsonArray = getValue(key) as JsonArray

    private fun readJob(where: String, element: JsonElement): Job {
        val job = element.withoutNull("title")
        (job as? JsonObject)?.get("salaries")?.let { it as? JsonArray }?.forEachIndexed { i, salary ->
            readItem("${where}的第 ${i + 1} 条月薪", SalaryRecord.serializer(), salary)
        }
        (job as? JsonObject)?.get("overtimeRules")?.let { it as? JsonArray }?.forEachIndexed { i, rule ->
            readItem("${where}的第 ${i + 1} 条加班规则", OvertimeRule.serializer(), rule)
        }
        (job as? JsonObject)?.get("baseSalaryPeriods")?.let { it as? JsonArray }?.forEachIndexed { i, period ->
            readItem("${where}的第 ${i + 1} 条底薪", BaseSalaryPeriod.serializer(), period)
        }
        if (job is JsonObject && "workSegments" !in job) reject("${where}缺少 workSegments")
        return readItem(where, Job.serializer(), job)
    }

    private fun <T> readItem(where: String, type: DeserializationStrategy<T>, item: JsonElement): T =
        decode(where) { strict.decodeFromJsonElement(type, item) }

    /** Optional text may be null in files written by other tools; it means the same as leaving it out. */
    private fun JsonElement.withoutNull(key: String): JsonElement =
        if (this is JsonObject && this[key] is JsonNull) JsonObject(this - key) else this

    @OptIn(ExperimentalSerializationApi::class)
    private fun <T> decode(where: String, block: () -> T): T = try {
        block()
    } catch (e: MissingFieldException) {
        reject("${where}缺少 ${e.missingFields.joinToString("、")}")
    } catch (_: IllegalArgumentException) { // includes SerializationException
        reject("${where}的内容格式不正确")
    } catch (_: DateTimeException) {
        reject("${where}的日期或时间不正确")
    }

    // endregion

    // region Consistency

    private fun check(data: AppData) {
        data.jobs.forEachIndexed { i, job -> checkJob(job.name.ifBlank { "第 ${i + 1} 份工作" }, job) }
        data.bonuses.forEachIndexed { i, bonus ->
            val where = "第 ${i + 1} 笔奖金"
            checkAmount(where, bonus.amountCents)
            checkDate(where, bonus.date)
            if (bonus.attributionYear != null && bonus.attributionYear !in YEARS) reject("${where}的归属年份不正确")
            if (data.jobs.none { it.id == bonus.jobId }) reject("${where}对应的工作不存在")
        }
        data.severances.forEachIndexed { i, severance ->
            val where = "第 ${i + 1} 笔赔偿金"
            checkAmount(where, severance.amountCents)
            checkDate(where, severance.date)
            if (data.jobs.none { it.id == severance.afterJobId }) reject("${where}对应的工作不存在")
        }
        checkIds("工作", data.jobs.map { it.id })
        checkIds("奖金", data.bonuses.map { it.id })
        checkIds("赔偿金", data.severances.map { it.id })
    }

    private fun checkJob(where: String, job: Job) {
        if (job.name.isBlank()) reject("${where}没有公司名称")
        checkDate(where, job.startDate)
        job.endDate?.let {
            checkDate(where, it)
            if (it < job.startDate) reject("${where}的离职日期早于入职日期")
        }
        Validation.segments(job.segments)?.let { reject("$where：$it") }
        job.salaries.forEach {
            val month = "$where ${it.month} 的月薪"
            checkAmount(month, it.netAmountCents)
            checkAmount(month, it.housingFundCents)
            it.paidDate?.let { date -> checkDate(month, date) }
            if (it.month !in job.months()) reject("${month}超出任职日期")
        }
        job.overtimeRules.forEachIndexed { i, rule ->
            val name = "${where}的第 ${i + 1} 条加班规则"
            checkDate(name, rule.startDate)
            rule.endDate?.let { checkDate(name, it) }
            Validation.overtimeRule(rule, job)?.let { reject("$name：$it") }
        }
        checkIds("${where}的加班规则", job.overtimeRules.map { it.id })
        if (job.salaries.distinctBy { it.month }.size < job.salaries.size) reject("${where}有重复月份的月薪")
        job.baseSalaryPeriods.forEach {
            val name = "$where ${it.startMonth} 的底薪"
            checkAmount(name, it.amountCents)
            Validation.baseSalaryPeriod(it, job)?.let { problem -> reject("$name：$problem") }
        }
        if (job.baseSalaryPeriods.distinctBy { it.startMonth }.size < job.baseSalaryPeriods.size) {
            reject("${where}有重复起始月份的底薪")
        }
    }

    private fun checkIds(what: String, ids: List<String>) {
        if (ids.any(String::isBlank)) reject("有${what}缺少 id")
        if (ids.distinct().size < ids.size) reject("有${what}的 id 重复")
    }

    private fun checkAmount(where: String, cents: Long) {
        if (cents < 0) reject("${where}金额不能是负数")
        if (cents > Money.MAX_CENTS) reject("${where}金额过大")
    }

    private fun checkDate(where: String, date: LocalDate) {
        if (date.year !in YEARS) reject("${where}的日期超出范围：$date")
    }

    // endregion

    private fun reject(message: String): Nothing = throw InvalidBackupException(message)
}
