package com.nominori.helpdesk.telemetry.live

import com.nominori.helpdesk.telemetry.dto.MetricSample

/**
 * Parser for the Prometheus text exposition format (also the OpenMetrics text format as Actuator serves it).
 * Comments other than `# TYPE` are skipped, and so are malformed lines.
 */
object PrometheusText {
    class Parsed(val types: Map<String, String>, val samples: List<MetricSample>)

    /** With [names], only samples of these metrics are kept (and counted against [maxSamples]). */
    fun parse(text: String, maxSamples: Int = 20_000, names: Set<String>? = null): Parsed {
        val types = LinkedHashMap<String, String>()
        val samples = ArrayList<MetricSample>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#")) {
                val parts = line.split(Regex("\\s+"), limit = 4)
                if (parts.size == 4 && parts[1] == "TYPE") types[parts[2]] = parts[3].lowercase()
                continue
            }
            if (names != null && line.takeWhile { it != '{' && !it.isWhitespace() } !in names) continue
            if (samples.size >= maxSamples) break
            parseSample(line)?.let(samples::add)
        }
        return Parsed(types, samples)
    }

    /** `name{label="value",...} value [timestamp]`, or null when the line is malformed. */
    fun parseSample(line: String): MetricSample? {
        var i = 0
        while (i < line.length && line[i] != '{' && !line[i].isWhitespace()) i++
        val name = line.substring(0, i)
        if (name.isEmpty()) return null
        val labels = LinkedHashMap<String, String>()
        if (i < line.length && line[i] == '{') {
            i++
            while (true) {
                while (i < line.length && (line[i] == ',' || line[i].isWhitespace())) i++
                if (i >= line.length) return null
                if (line[i] == '}') { i++; break }
                val eq = line.indexOf('=', i)
                if (eq < 0 || eq + 1 >= line.length || line[eq + 1] != '"') return null
                val key = line.substring(i, eq).trim()
                i = eq + 2
                val value = StringBuilder()
                while (true) {
                    if (i >= line.length) return null
                    val c = line[i++]
                    when {
                        c == '"' -> break
                        c == '\\' && i < line.length -> when (val e = line[i++]) {
                            'n' -> value.append('\n')
                            else -> value.append(e)
                        }
                        else -> value.append(c)
                    }
                }
                labels[key] = value.toString()
            }
        }
        val rest = line.substring(i).trim().split(Regex("\\s+"))
        val value = rest.firstOrNull()?.let(::number) ?: return null
        return MetricSample(name, labels, value)
    }

    private fun number(s: String): Double? = when (s) {
        "+Inf", "Inf" -> Double.POSITIVE_INFINITY
        "-Inf" -> Double.NEGATIVE_INFINITY
        "NaN" -> Double.NaN
        else -> s.toDoubleOrNull()
    }
}
