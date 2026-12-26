package com.nominori.helpdesk.connection.service

import com.nominori.helpdesk.connection.dto.FieldSpec
import com.nominori.helpdesk.crypto.service.SecretCipher
import org.springframework.stereotype.Component
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.readValue

/** Reads/writes config JSON, encrypting the fields marked secret. */
@Component
class ConfigCodec(private val json: JsonMapper, private val cipher: SecretCipher) {

    /** Decrypted values, for execution only. */
    fun decode(stored: String): Map<String, String> =
        json.readValue<Map<String, String>>(stored).mapValues { cipher.decrypt(it.value) }

    /** Values safe to show in the UI: secrets are blanked. */
    fun masked(fields: List<FieldSpec>, stored: String): Map<String, String> {
        val secrets = fields.filter { it.secret }.map { it.name }.toSet()
        return json.readValue<Map<String, String>>(stored).mapValues {
            // also blank values whose field was secret when they were stored, e.g. in an older version of a plugin
            if (it.key in secrets || it.value.startsWith(SecretCipher.PREFIX)) "" else it.value
        }
    }

    /** A blank secret keeps the previously stored value (secrets are write-only in the UI). */
    fun encode(fields: List<FieldSpec>, input: Map<String, String>, existingStored: String?): String {
        val existing = existingStored?.let { json.readValue<Map<String, String>>(it) }.orEmpty()
        val out = LinkedHashMap<String, String>()
        for (f in fields) {
            val v = input[f.name].orEmpty().trim()
            out[f.name] = when {
                f.secret && v.isEmpty() -> existing[f.name].orEmpty()
                f.secret -> cipher.encrypt(v)
                else -> v
            }
            require(!f.required || out[f.name]!!.isNotEmpty()) { "${f.label} is required" }
        }
        return json.writeValueAsString(out)
    }

    /** [stored] with secret [field] replaced by [value] (encrypted), or emptied when [value] is null. */
    fun withSecret(stored: String, field: String, value: String?): String {
        val values = LinkedHashMap(json.readValue<Map<String, String>>(stored))
        values[field] = value?.let { cipher.encrypt(it) }.orEmpty()
        return json.writeValueAsString(values)
    }
}
