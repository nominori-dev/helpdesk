package com.nominori.helpdesk.telemetry.live

import com.google.protobuf.ByteString
import io.opentelemetry.proto.collector.logs.v1.ExportLogsServiceRequest
import io.opentelemetry.proto.common.v1.AnyValue
import io.opentelemetry.proto.common.v1.KeyValue
import io.opentelemetry.proto.logs.v1.LogRecord
import io.opentelemetry.proto.logs.v1.ResourceLogs
import io.opentelemetry.proto.logs.v1.ScopeLogs
import io.opentelemetry.proto.resource.v1.Resource
import tools.jackson.databind.json.JsonMapper
import kotlin.test.Test
import kotlin.test.assertEquals

class OtlpLogsTest {
    private val json = JsonMapper.builder().build()

    @Test
    fun `decodes OTLP JSON logs with service name, severity and attributes`() {
        val body = """
            {"resourceLogs":[{"resource":{"attributes":[{"key":"service.name","value":{"stringValue":"shop"}}]},
              "scopeLogs":[{"logRecords":[
                {"timeUnixNano":"1700000000123000000","severityNumber":17,"body":{"stringValue":"payment failed"},
                 "attributes":[{"key":"order","value":{"intValue":"42"}}]}
              ]}]}]}
        """.trimIndent().toByteArray()
        val line = OtlpLogs.fromJson(json, body).single()
        assertEquals("shop", line.service)
        assertEquals(1700000000123, line.line.at)
        assertEquals("ERROR", line.line.level)
        assertEquals("payment failed", line.line.text)
        assertEquals(mapOf("order" to "42"), line.line.attributes)
    }

    @Test
    fun `decodes OTLP protobuf logs`() {
        val req = ExportLogsServiceRequest.newBuilder().addResourceLogs(
            ResourceLogs.newBuilder()
                .setResource(Resource.newBuilder().addAttributes(kv("service.name", "api")))
                .addScopeLogs(
                    ScopeLogs.newBuilder().addLogRecords(
                        LogRecord.newBuilder().setTimeUnixNano(2_000_000).setSeverityText("WARN")
                            .setBody(AnyValue.newBuilder().setStringValue("disk 91%"))
                            .addAttributes(KeyValue.newBuilder().setKey("raw").setValue(AnyValue.newBuilder().setBytesValue(ByteString.copyFrom(byteArrayOf(1, 2)))))
                    )
                )
        ).build()
        val line = OtlpLogs.fromProtobuf(req.toByteArray()).single()
        assertEquals("api", line.service)
        assertEquals(2, line.line.at)
        assertEquals("WARN", line.line.level)
        assertEquals("disk 91%", line.line.text)
        assertEquals("<2 bytes>", line.line.attributes?.get("raw"))
    }

    private fun kv(key: String, value: String) =
        KeyValue.newBuilder().setKey(key).setValue(AnyValue.newBuilder().setStringValue(value)).build()
}
