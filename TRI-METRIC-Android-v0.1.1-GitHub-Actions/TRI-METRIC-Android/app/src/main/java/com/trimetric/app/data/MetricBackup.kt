package com.trimetric.app.data

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

data class MetricBackup(
    val exportedAt: Long,
    val records: List<MetricEntity>
)

object MetricBackupCodec {
    const val FORMAT = "com.trimetric.room-backup"
    const val FORMAT_VERSION = 1

    private val json = Json { prettyPrint = true }
    private val recordFields = setOf(
        "id", "metricKey", "value", "unit", "measuredAt", "importedAt",
        "source", "sourceRecordId", "confidence"
    )

    fun encode(records: List<MetricEntity>, exportedAt: Long = System.currentTimeMillis()): String {
        validateRecords(records)
        val root = buildJsonObject {
            put("format", FORMAT)
            put("formatVersion", FORMAT_VERSION)
            put("exportedAt", exportedAt)
            put("records", JsonArray(records.map(::encodeRecord)))
        }
        return json.encodeToString(JsonObject.serializer(), root)
    }

    fun decode(content: String): MetricBackup {
        val root = json.parseToJsonElement(content) as? JsonObject
            ?: throw IllegalArgumentException("Резервная копия должна быть JSON-объектом")
        require(root.keys == setOf("format", "formatVersion", "exportedAt", "records")) {
            "Структура резервной копии не поддерживается"
        }
        require(root.requiredString("format") == FORMAT) { "Это не резервная копия TRI-METRIC" }
        require(root.requiredInt("formatVersion") == FORMAT_VERSION) {
            "Версия формата резервной копии не поддерживается"
        }
        val recordsElement = root["records"] as? JsonArray
            ?: throw IllegalArgumentException("В резервной копии отсутствует список измерений")
        val records = recordsElement.map(::decodeRecord)
        validateRecords(records)
        return MetricBackup(root.requiredLong("exportedAt"), records)
    }

    private fun encodeRecord(record: MetricEntity): JsonObject = buildJsonObject {
        put("id", record.id)
        put("metricKey", record.metricKey)
        put("value", JsonPrimitive(record.value))
        put("unit", record.unit)
        put("measuredAt", record.measuredAt?.let(::JsonPrimitive) ?: JsonNull)
        put("importedAt", record.importedAt)
        put("source", record.source)
        put("sourceRecordId", record.sourceRecordId)
        put("confidence", JsonPrimitive(record.confidence))
    }

    private fun decodeRecord(element: kotlinx.serialization.json.JsonElement): MetricEntity {
        val record = element as? JsonObject
            ?: throw IllegalArgumentException("Измерение должно быть JSON-объектом")
        require(record.keys == recordFields) { "Поля измерения не соответствуют версии формата" }
        val value = record.requiredDouble("value")
        val confidence = record.requiredFloat("confidence")
        require(value.isFinite() && confidence.isFinite()) { "Значения измерения должны быть конечными числами" }
        val measuredAtElement = record["measuredAt"]
            ?: throw IllegalArgumentException("Отсутствует поле measuredAt")
        val measuredAt = when (measuredAtElement) {
            JsonNull -> null
            else -> measuredAtElement.jsonLong("measuredAt")
        }

        return MetricEntity(
            id = record.requiredLong("id"),
            metricKey = record.requiredString("metricKey"),
            value = value,
            unit = record.requiredString("unit"),
            measuredAt = measuredAt,
            importedAt = record.requiredLong("importedAt"),
            source = record.requiredString("source"),
            sourceRecordId = record.requiredString("sourceRecordId"),
            confidence = confidence,
            rawText = null
        )
    }

    private fun validateRecords(records: List<MetricEntity>) {
        val ids = HashSet<Long>()
        val sourceIds = HashSet<Pair<String, String>>()
        records.forEach { record ->
            require(record.id > 0) { "Идентификаторы измерений должны быть положительными" }
            require(record.value.isFinite() && record.confidence.isFinite()) {
                "Значения измерения должны быть конечными числами"
            }
            require(ids.add(record.id)) { "В резервной копии повторяется идентификатор измерения" }
            require(sourceIds.add(record.source to record.sourceRecordId)) {
                "В резервной копии повторяется идентификатор источника"
            }
        }
    }

    private fun JsonObject.requiredString(name: String): String =
        (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: throw IllegalArgumentException("Поле $name должно быть строкой")

    private fun JsonObject.requiredLong(name: String): Long =
        (this[name] as? JsonPrimitive)?.longOrNull
            ?: throw IllegalArgumentException("Поле $name должно быть целым числом")

    private fun JsonObject.requiredInt(name: String): Int =
        (this[name] as? JsonPrimitive)?.let { primitive ->
            if (primitive.booleanOrNull == null) primitive.content.toIntOrNull() else null
        } ?: throw IllegalArgumentException("Поле $name должно быть целым числом")

    private fun JsonObject.requiredDouble(name: String): Double =
        (this[name] as? JsonPrimitive)?.doubleOrNull
            ?: throw IllegalArgumentException("Поле $name должно быть числом")

    private fun JsonObject.requiredFloat(name: String): Float =
        (this[name] as? JsonPrimitive)?.floatOrNull
            ?: throw IllegalArgumentException("Поле $name должно быть числом")

    private fun kotlinx.serialization.json.JsonElement.jsonLong(name: String): Long =
        (this as? JsonPrimitive)?.longOrNull
            ?: throw IllegalArgumentException("Поле $name должно быть целым числом или null")
}

data class BackupMergePlan(
    val additions: List<MetricEntity>,
    val duplicateCount: Int,
    val conflicts: List<String>
)

sealed interface BackupMergeResult {
    data class Merged(val addedCount: Int, val duplicateCount: Int) : BackupMergeResult
    data class Conflicts(val sourceRecordIds: List<String>) : BackupMergeResult
}

object MetricBackupMergePlanner {
    fun plan(incoming: List<MetricEntity>, existing: List<MetricEntity>): BackupMergePlan {
        val existingBySourceId = existing.associateBy { it.source to it.sourceRecordId }
        val additions = mutableListOf<MetricEntity>()
        val conflicts = mutableListOf<String>()
        var duplicateCount = 0

        incoming.forEach { imported ->
            val stored = existingBySourceId[imported.source to imported.sourceRecordId]
            when {
                stored == null -> additions += imported
                stored.hasSameBackupFields(imported) -> duplicateCount++
                else -> conflicts += "${imported.source}:${imported.sourceRecordId}"
            }
        }
        return BackupMergePlan(additions, duplicateCount, conflicts)
    }

    private fun MetricEntity.hasSameBackupFields(other: MetricEntity): Boolean =
        metricKey == other.metricKey &&
            value.toBits() == other.value.toBits() &&
            unit == other.unit &&
            measuredAt == other.measuredAt &&
            importedAt == other.importedAt &&
            source == other.source &&
            sourceRecordId == other.sourceRecordId &&
            confidence.toBits() == other.confidence.toBits()
}
