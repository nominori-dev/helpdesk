package com.nominori.helpdesk.issuesync.migration

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class IssueLinkBackfillTest {
    @Test
    fun `parses GitHub and GitHub Enterprise issue URLs`() {
        assertEquals("o/r" to 7L, IssueLinkBackfill.parse("GITHUB", "https://github.com/o/r/issues/7"))
        assertEquals("org/repo.js" to 12L, IssueLinkBackfill.parse("GITHUB", "https://ghe.corp/org/repo.js/issues/12"))
        assertNull(IssueLinkBackfill.parse("GITHUB", "https://github.com/o/r/pull/7"))
    }

    @Test
    fun `parses GitLab issue URLs with nested groups`() {
        assertEquals("g/sub/p" to 3L, IssueLinkBackfill.parse("GITLAB", "https://gitlab.com/g/sub/p/-/issues/3"))
        assertEquals("g/p" to 4L, IssueLinkBackfill.parse("GITLAB", "https://gl.local/g/p/issues/4"))
        assertNull(IssueLinkBackfill.parse("GITLAB", "https://gitlab.com/g/p/-/merge_requests/3"))
        assertNull(IssueLinkBackfill.parse("CUSTOM_HTTP", "https://gitlab.com/g/p/-/issues/3"))
    }
}
