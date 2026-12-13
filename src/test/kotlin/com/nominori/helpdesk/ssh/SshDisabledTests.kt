package com.nominori.helpdesk.ssh

import com.nominori.helpdesk.ssh.controller.internal.SshController
import com.nominori.helpdesk.ssh.terminal.SshTerminalHandler
import org.apache.sshd.client.SshClient
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.ApplicationContext
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Web SSH is deprecated (ADR-0009): with the default configuration nothing of it is reachable. */
@SpringBootTest
@AutoConfigureMockMvc
class SshDisabledTests(@Autowired val context: ApplicationContext, @Autowired val mvc: MockMvc) {

    @Test
    @Suppress("DEPRECATION")
    fun `web ssh is off by default`() {
        for (type in listOf(SshController::class.java, SshTerminalHandler::class.java, SshClient::class.java)) {
            assertTrue(context.getBeanNamesForType(type).isEmpty(), "unexpected ${type.simpleName} bean")
        }
        val admin = user("admin").roles("ADMIN")
        assertEquals(404, mvc.perform(get("/internal/api/ssh/hosts").with(admin)).andReturn().response.status)
    }
}
