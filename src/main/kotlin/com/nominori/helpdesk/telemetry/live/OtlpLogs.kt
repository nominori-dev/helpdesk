package com.nominori.helpdesk.telemetry.live

import com.nominori.helpdesk.telemetry.dto.LogLine
import io.opentelemetry.proto.collector.logs.v1.ExportLogsServiceRequest
import io.opentelemetry.proto.common.v1.AnyValue
import io.opentelemetry.proto.common.v1.KeyValue
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper

/** A log record received over OTLP, with the `service.name` of its resource. */
data class OtlpLogLine(val service: String?, val line: LogLine)

/** Decodes OTLP/HTTP log export requests, protobuf or JSON encoded (OTLP 1.x). */
object OtlpLogs {
    private const val MAX_TEXT = 8_000
    private const val MAX_RECORDS = 5_000
    private const val MAX_ATTRIBUTES = 64
    private const val MAX_KEY = 200
    private const val MAX_VALUE = 1_000

    fun fromProtobuf(bytes: ByteArray): List<OtlpLogLine> {
        val req = ExportLogsServiceRequest.parseFrom(bytes)
        val out = ArrayList<OtlpLogLine>()
        for (rl in req.resourceLogsList) {
            val service = rl.resource.attributesList.firstOrNull { it.key == "service.name" }?.value?.let { render(it).take(MAX_KEY) }
            for (sl in rl.scopeLogsList) for (r in sl.logRecordsList) {
                if (out.size >= MAX_RECORDS) return out
                val nanos = if (r.timeUnixNano != 0L) r.timeUnixNano else r.observedTimeUnixNano
                out += OtlpLogLine(
                    service,
                    LogLine(
                        at = nanos.takeIf { it > 0 }?.div(1_000_000),
                        level = level(r.severityNumberValue, r.severityText),
                        text = render(r.body).take(MAX_TEXT),
                        service = service,
                        attributes = attributes(r.attributesList),
                    ),
                )
            }
        }
        return out
    }

    fun fromJson(json: JsonMapper, bytes: ByteArray): List<OtlpLogLine> {
        val root = json.readTree(bytes)
        val out = ArrayList<OtlpLogLine>()
        for (rl in root.path("resourceLogs")) {
            val service = rl.path("resource").path("attributes")
                .firstOrNull { it.path("key").asString("") == "service.name" }?.path("value")?.let { render(it).take(MAX_KEY) }
            for (sl in rl.path("scopeLogs")) for (r in sl.path("logRecords")) {
                if (out.size >= MAX_RECORDS) return out
                val nanos = listOf("timeUnixNano", "observedTimeUnixNano")
                    .firstNotNullOfOrNull { r.path(it).asString("").toLongOrNull()?.takeIf { n -> n > 0 } }
                val attrs = r.path("attributes").take(MAX_ATTRIBUTES)
                    .associate { it.path("key").asString("").take(MAX_KEY) to render(it.path("value")).take(MAX_VALUE) }
                out += OtlpLogLine(
                    service,
                    LogLine(
                        at = nanos?.div(1_000_000),
                        level = level(r.path("severityNumber").asInt(0), r.path("severityText").asString("")),
                        text = render(r.path("body")).take(MAX_TEXT),
                        service = service,
                        attributes = attrs.ifEmpty { null },
                    ),
                )
            }
        }
        return out
    }

    /**
     * One of TRACE..FATAL: from the severity number, else from the sender's own name for the level (.NET "Critical",
     * syslog "err" ...). An unknown name is kept as it is.
     */
    fun level(number: Int, text: String): String? {
        severity(number)?.let { return it }
        val name = text.trim().uppercase().take(20)
        return when (name.trimEnd('2', '3', '4')) {
            "" -> null
            "TRACE", "VERBOSE", "FINER", "FINEST" -> "TRACE"
            "DEBUG", "FINE" -> "DEBUG"
            "INFO", "INFORMATION", "INFORMATIONAL", "NOTICE", "CONFIG" -> "INFO"
            "WARN", "WARNING" -> "WARN"
            "ERROR", "ERR", "SEVERE" -> "ERROR"
            "FATAL", "CRITICAL", "CRIT", "ALERT", "EMERG", "EMERGENCY", "PANIC" -> "FATAL"
            else -> name
        }
    }

    /** Severity number ranges of the OpenTelemetry log data model. */
    fun severity(number: Int): String? = when (number) {
        in 1..4 -> "TRACE"
        in 5..8 -> "DEBUG"
        in 9..12 -> "INFO"
        in 13..16 -> "WARN"
        in 17..20 -> "ERROR"
        in 21..24 -> "FATAL"
        else -> null
    }

    private fun attributes(list: List<KeyValue>) =
        list.take(MAX_ATTRIBUTES).associate { it.key.take(MAX_KEY) to render(it.value).take(MAX_VALUE) }.ifEmpty { null }

    private fun render(v: AnyValue): String = when (v.valueCase) {
        AnyValue.ValueCase.STRING_VALUE -> v.stringValue
        AnyValue.ValueCase.BOOL_VALUE -> v.boolValue.toString()
        AnyValue.ValueCase.INT_VALUE -> v.intValue.toString()
        AnyValue.ValueCase.DOUBLE_VALUE -> v.doubleValue.toString()
        AnyValue.ValueCase.ARRAY_VALUE -> v.arrayValue.valuesList.joinToString(", ", "[", "]") { render(it) }
        AnyValue.ValueCase.KVLIST_VALUE -> v.kvlistValue.valuesList.joinToString(", ", "{", "}") { "${it.key}=${render(it.value)}" }
        AnyValue.ValueCase.BYTES_VALUE -> "<${v.bytesValue.size()} bytes>"
        else -> ""
    }

    /** AnyValue in OTLP JSON: one of stringValue, boolValue, intValue (string), doubleValue, arrayValue, kvlistValue. */
    private fun render(v: JsonNode): String = when {
        v.has("stringValue") -> v.path("stringValue").asString("")
        v.has("boolValue") -> v.path("boolValue").asBoolean(false).toString()
        v.has("intValue") -> v.path("intValue").asString("")
        v.has("doubleValue") -> v.path("doubleValue").asDouble(0.0).toString()
        v.has("arrayValue") -> v.path("arrayValue").path("values").joinToString(", ", "[", "]") { render(it) }
        v.has("kvlistValue") -> v.path("kvlistValue").path("values")
            .joinToString(", ", "{", "}") { "${it.path("key").asString("")}=${render(it.path("value"))}" }
        v.has("bytesValue") -> "<bytes>"
        else -> ""
    }
}
