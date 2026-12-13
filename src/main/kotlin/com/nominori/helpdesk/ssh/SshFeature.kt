package com.nominori.helpdesk.ssh

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty

/**
 * Web SSH is **deprecated and disabled** (ADR-0009, status "Deprecated"): it stays in the code base but needs an
 * in-depth security review before it may be offered again. Open questions include the gateway seeing terminal
 * content, the browser signing an SSH session id it cannot verify, and the lack of post-quantum key exchange and
 * key types.
 *
 * Beans annotated with this exist only when `helpdesk.ssh.enabled=true`. Off by default, so no SSH endpoint,
 * WebSocket or client is created. The `ssh_host` and `ssh_session_log` tables stay as they are.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
@ConditionalOnBooleanProperty(SshFeature.ENABLED_PROPERTY)
annotation class WhenSshEnabled

object SshFeature {
    const val ENABLED_PROPERTY = "helpdesk.ssh.enabled"
}
