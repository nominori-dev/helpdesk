package com.nominori.helpdesk.security.ui

import com.nominori.helpdesk.security.dto.UserPreferencesDto
import com.nominori.helpdesk.security.model.ColorPalette
import com.nominori.helpdesk.security.model.ColorSchemePreference
import com.nominori.helpdesk.security.service.UserService
import com.nominori.helpdesk.ui.MainLayout
import com.nominori.helpdesk.ui.ThemeSupport
import com.nominori.helpdesk.ui.currentUsername
import com.nominori.helpdesk.ui.info
import com.nominori.helpdesk.ui.safely
import com.vaadin.flow.component.UI
import com.vaadin.flow.component.button.Button
import com.vaadin.flow.component.button.ButtonVariant
import com.vaadin.flow.component.combobox.ComboBox
import com.vaadin.flow.component.html.H3
import com.vaadin.flow.component.html.Span
import com.vaadin.flow.component.orderedlayout.FlexComponent
import com.vaadin.flow.component.orderedlayout.HorizontalLayout
import com.vaadin.flow.component.orderedlayout.VerticalLayout
import com.vaadin.flow.component.radiobutton.RadioButtonGroup
import com.vaadin.flow.component.textfield.PasswordField
import com.vaadin.flow.router.PageTitle
import com.vaadin.flow.router.Route
import jakarta.annotation.security.PermitAll

@Route("account", layout = MainLayout::class)
@PageTitle("My account | Helpdesk")
@PermitAll
class ProfileView(private val users: UserService) : VerticalLayout() {
    init {
        add(appearanceSection(), passwordSection())
        isPadding = true
        width = "460px"
    }

    private fun appearanceSection(): VerticalLayout {
        val saved = users.preferences(currentUsername())
        val scheme = RadioButtonGroup<ColorSchemePreference>("Color scheme").apply {
            setItems(ColorSchemePreference.entries)
            setItemLabelGenerator { it.label }
            value = saved.colorScheme
        }
        val palette = ComboBox<ColorPalette>("Accent color").apply {
            setItems(ColorPalette.entries)
            setItemLabelGenerator { it.label }
            isAllowCustomValue = false
            setRenderer(com.vaadin.flow.data.renderer.ComponentRenderer { p ->
                HorizontalLayout(
                    Span().apply {
                        style.set("width", "1em").set("height", "1em").set("border-radius", "50%")
                            .set("background", p.swatch).set("display", "inline-block")
                    },
                    Span(p.label),
                ).apply { defaultVerticalComponentAlignment = FlexComponent.Alignment.CENTER }
            })
            value = saved.palette
            setWidthFull()
        }

        fun current() = UserPreferencesDto(scheme.value ?: ColorSchemePreference.SYSTEM, palette.value ?: ColorPalette.DEFAULT)
        // Live preview: applied to this browser tab immediately, persisted on Save.
        val preview = { UI.getCurrent()?.let { ThemeSupport.apply(it, current().toTheme()) }; Unit }
        scheme.addValueChangeListener { preview() }
        palette.addValueChangeListener { preview() }

        return VerticalLayout(
            H3("Appearance"), scheme, palette,
            Button("Save appearance") {
                safely { users.updatePreferences(currentUsername(), current()); info("Appearance saved") }
            }.apply { addThemeVariants(ButtonVariant.LUMO_PRIMARY) },
        ).apply { isPadding = false }
    }

    private fun passwordSection(): VerticalLayout {
        val current = PasswordField("Current password")
        val next = PasswordField("New password (min 10 chars)")
        val repeat = PasswordField("Repeat new password")
        return VerticalLayout(
            H3("Change password for ${currentUsername()}"), current, next, repeat,
            Button("Change password") {
                safely {
                    require(next.value == repeat.value) { "Passwords do not match" }
                    users.changeOwnPassword(currentUsername(), current.value, next.value)
                    current.clear(); next.clear(); repeat.clear()
                    info("Password changed")
                }
            }.apply { addThemeVariants(ButtonVariant.LUMO_PRIMARY) },
        ).apply { isPadding = false }
    }
}
