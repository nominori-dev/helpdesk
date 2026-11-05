package com.nominori.helpdesk.ui

import com.vaadin.flow.component.UI
import com.vaadin.flow.component.button.Button
import com.vaadin.flow.component.button.ButtonVariant
import com.vaadin.flow.component.confirmdialog.ConfirmDialog
import com.vaadin.flow.component.dialog.Dialog
import com.vaadin.flow.component.html.Pre
import com.vaadin.flow.component.html.Span
import com.vaadin.flow.component.notification.Notification
import com.vaadin.flow.component.notification.NotificationVariant
import com.vaadin.flow.component.orderedlayout.VerticalLayout
import com.vaadin.flow.component.textfield.TextField
import org.slf4j.LoggerFactory
import org.springframework.security.core.context.SecurityContextHolder

private val log = LoggerFactory.getLogger("ui")

fun currentUsername(): String = SecurityContextHolder.getContext().authentication?.name.orEmpty()

fun isAdmin(): Boolean =
    SecurityContextHolder.getContext().authentication?.authorities?.any { it.authority == "ROLE_ADMIN" } == true

fun info(message: String) {
    Notification.show(message, 3500, Notification.Position.BOTTOM_START)
}

fun error(message: String) {
    Notification.show(message, 6000, Notification.Position.BOTTOM_START)
        .addThemeVariants(NotificationVariant.LUMO_ERROR)
}

/** Runs a UI action; business-rule violations are shown as a notification instead of a stack trace. */
fun safely(action: () -> Unit) {
    try {
        action()
    } catch (e: IllegalArgumentException) {
        error(e.message ?: "Invalid input")
    } catch (e: IllegalStateException) {
        error(e.message ?: "Operation failed")
    } catch (e: Exception) {
        log.error("UI action failed", e)
        error("Unexpected error: ${e.javaClass.simpleName}")
    }
}

fun confirm(title: String, text: String, confirmLabel: String = "Delete", onConfirm: () -> Unit) {
    ConfirmDialog().apply {
        setHeader(title)
        setText(text)
        setCancelable(true)
        setConfirmText(confirmLabel)
        setConfirmButtonTheme("error primary")
        addConfirmListener { safely(onConfirm) }
    }.open()
}

fun badge(text: String, theme: String): Span = Span(text).apply { element.themeList.add("badge $theme") }

/** Shows a secret exactly once (new/rotated API key). */
fun showApiKeyOnce(projectName: String, apiKey: String) {
    val dialog = Dialog().apply { headerTitle = "API key for \"$projectName\""; width = "640px" }
    val field = TextField("API key (shown only once — copy it now)").apply {
        value = apiKey
        isReadOnly = true
        setWidthFull()
    }
    val copy = Button("Copy") {
        UI.getCurrent().page.executeJs("navigator.clipboard.writeText(\$0)", apiKey)
        info("Copied")
    }
    val example = Pre(
        """curl -X POST '<helpdesk-url>/api/v1/reports' \
  -H 'Content-Type: application/json' \
  -H 'X-Api-Key: $apiKey' \
  -d '{"projectName":"$projectName","title":"Crash on save","severity":"HIGH",
       "appVersion":"1.4.2","os":"macOS 15","stackTrace":"…","reproSteps":"1. …",
       "metadata":{"locale":"en-US"}}'"""
    ).apply { style.set("font-size", "var(--lumo-font-size-xs)").set("overflow-x", "auto") }
    dialog.add(VerticalLayout(field, copy, example).apply { isPadding = false })
    dialog.footer.add(Button("Close") { dialog.close() }.apply { addThemeVariants(ButtonVariant.LUMO_PRIMARY) })
    dialog.open()
}
