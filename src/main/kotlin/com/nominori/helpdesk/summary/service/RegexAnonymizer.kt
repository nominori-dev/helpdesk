package com.nominori.helpdesk.summary.service

import org.springframework.stereotype.Component

/**
 * Rule-based scrubber for free text (descriptions, stack traces, repro steps, metadata).
 * Rules run in order; secrets/tokens first so later rules can't partially mangle them.
 */
@Component
class RegexAnonymizer : Anonymizer {
    private class Rule(pattern: String, val replacement: String) {
        val regex = Regex(pattern)
    }

    private val rules = listOf(
        Rule("eyJ[A-Za-z0-9_-]{5,}\\.[A-Za-z0-9_-]{5,}\\.[A-Za-z0-9_-]*", "[TOKEN]"),
        Rule("(?i)\\bBearer\\s+[A-Za-z0-9._~+/=-]+", "Bearer [TOKEN]"),
        Rule("(?i)\\bBasic\\s+[A-Za-z0-9+/]{8,}={0,2}", "Basic [TOKEN]"),
        Rule("\\b(?:gh[pousr]_[A-Za-z0-9]{20,}|glpat-[A-Za-z0-9_-]{16,}|AKIA[0-9A-Z]{16}|xox[baprs]-[A-Za-z0-9-]{10,})", "[TOKEN]"),
        Rule(
            "(?i)\\b(api[_-]?key|access[_-]?token|auth[_-]?token|token|secret|password|passwd|pwd)(\"?\\s*[=:]\\s*\"?)[^\\s\"',;&]+",
            "\$1\$2[REDACTED]"
        ),
        Rule("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}", "[EMAIL]"),
        Rule("\\b[a-fA-F0-9]{32,}\\b", "[TOKEN]"),
        Rule("\\b(?:(?:25[0-5]|2[0-4]\\d|1?\\d?\\d)\\.){3}(?:25[0-5]|2[0-4]\\d|1?\\d?\\d)\\b", "[IP]"),
        Rule("(?i)(?<![\\w:])(?:[0-9a-f]{1,4}:){7}[0-9a-f]{1,4}(?![\\w:])", "[IP]"),
        Rule("(?i)(?<![\\w:])[0-9a-f]{1,4}(?::[0-9a-f]{1,4}){0,6}::(?:[0-9a-f]{1,4}(?::[0-9a-f]{1,4}){0,6})?(?![\\w:])", "[IP]"),
        Rule("(?i)(?<![\\w:])::[0-9a-f]{1,4}(?::[0-9a-f]{1,4}){0,6}(?![\\w:])", "[IP]"),
        Rule("(?i)(/Users/|/home/)[^/\\s\"']+", "\$1[USER]"),
        Rule("(?i)([A-Za-z]:\\\\Users\\\\)[^\\\\\\s\"']+", "\$1[USER]"),
    )

    override fun apply(text: String?): String {
        if (text.isNullOrEmpty()) return ""
        return rules.fold(text) { acc, rule -> rule.regex.replace(acc, rule.replacement) }
    }
}
