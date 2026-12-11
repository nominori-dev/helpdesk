package com.nominori.helpdesk.connection.ui

import com.nominori.helpdesk.connection.dto.FieldSpec
import com.vaadin.flow.component.AbstractField
import com.vaadin.flow.component.Component
import com.vaadin.flow.component.orderedlayout.VerticalLayout
import com.vaadin.flow.component.textfield.PasswordField
import com.vaadin.flow.component.textfield.TextArea
import com.vaadin.flow.component.textfield.TextField

/**
 * A form generated from [FieldSpec]s. [stored] are the current non-secret values; secret fields are write-only
 * (blank = keep the stored value when [editing]).
 */
class FieldForm(fields: List<FieldSpec>, stored: Map<String, String>, editing: Boolean) {
    val layout = VerticalLayout().apply { isPadding = false }
    private val inputs = LinkedHashMap<String, AbstractField<*, String>>()

    init {
        for (f in fields) {
            val initial = if (f.secret) "" else stored[f.name] ?: f.default
            val ph = if (f.secret && editing) "stored — leave blank to keep" else f.placeholder
            val help = when {
                !f.secret -> null
                editing -> "Stored encrypted; blank keeps the current value."
                else -> "Stored encrypted."
            }
            val field: AbstractField<*, String> = when {
                f.multiline -> TextArea(f.label).apply {
                    minHeight = "110px"; value = initial; placeholder = ph; setWidthFull(); helperText = help
                }
                f.secret -> PasswordField(f.label).apply {
                    value = initial; placeholder = ph; setWidthFull(); helperText = help
                }
                else -> TextField(f.label).apply { value = initial; placeholder = ph; setWidthFull() }
            }
            inputs[f.name] = field
            layout.add(field as Component)
        }
    }

    fun values(): Map<String, String> = inputs.mapValues { it.value.value.orEmpty() }
}
