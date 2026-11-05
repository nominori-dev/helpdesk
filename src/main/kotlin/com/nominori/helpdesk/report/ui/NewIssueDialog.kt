package com.nominori.helpdesk.report.ui

import com.nominori.helpdesk.project.dto.ProjectDto
import com.nominori.helpdesk.project.service.ProjectService
import com.nominori.helpdesk.report.dto.CreateIssueRequest
import com.nominori.helpdesk.report.model.Severity
import com.nominori.helpdesk.report.service.ReportService
import com.nominori.helpdesk.ui.info
import com.nominori.helpdesk.ui.safely
import com.vaadin.flow.component.button.Button
import com.vaadin.flow.component.button.ButtonVariant
import com.vaadin.flow.component.checkbox.Checkbox
import com.vaadin.flow.component.combobox.ComboBox
import com.vaadin.flow.component.dialog.Dialog
import com.vaadin.flow.component.orderedlayout.HorizontalLayout
import com.vaadin.flow.component.orderedlayout.VerticalLayout
import com.vaadin.flow.component.textfield.TextArea
import com.vaadin.flow.component.textfield.TextField

/** Form for entering an issue by hand. [onCreated] runs after a successful save. */
class NewIssueDialog(
    private val reports: ReportService,
    private val projects: ProjectService,
    private val onCreated: () -> Unit,
) {
    fun open(preselected: ProjectDto? = null) {
        val dialog = Dialog().apply { headerTitle = "New issue"; width = "720px"; maxWidth = "95vw" }
        val available = projects.list()
        val project = ComboBox<ProjectDto>("Project").apply {
            setItems(available)
            setItemLabelGenerator { it.name + if (it.isDefault) " (default)" else "" }
            isAllowCustomValue = false
            isRequired = true
            // Prefer the filtered project, else the first real project (the Default one only catches strays).
            value = preselected ?: available.firstOrNull { !it.isDefault } ?: available.firstOrNull()
            errorMessage = "Choose a project"
            setWidthFull()
        }
        val title = TextField("Title").apply {
            setWidthFull(); isRequired = true; maxLength = 300; errorMessage = "Title is required"
            addValueChangeListener { isInvalid = false }
        }
        val severity = ComboBox<Severity>("Severity").apply { setItems(Severity.entries); value = Severity.MEDIUM }
        val appVersion = TextField("App version").apply { maxLength = 100 }
        val os = TextField("OS").apply { maxLength = 150 }
        val description = TextArea("Description").apply { setWidthFull(); minHeight = "110px"; maxLength = 20_000 }
        val repro = TextArea("Reproduction steps").apply { setWidthFull(); minHeight = "90px"; maxLength = 20_000 }
        val run = Checkbox("Run the project's pipeline (creates the external issues)")
        // Pipelines only exist for real projects: tick it by default there, and disable it for Default.
        fun syncRun(p: ProjectDto?) {
            val runnable = p != null && !p.isDefault
            run.isEnabled = runnable
            run.value = runnable
        }
        project.addValueChangeListener { project.isInvalid = false; syncRun(it.value) }
        syncRun(project.value)

        dialog.add(
            VerticalLayout(project, title, HorizontalLayout(severity, appVersion, os), description, repro, run)
                .apply { isPadding = false }
        )
        dialog.footer.add(
            Button("Cancel") { dialog.close() },
            Button("Create") {
                val p = project.value
                if (p == null || title.value.isBlank()) {
                    project.isInvalid = p == null
                    title.isInvalid = title.value.isBlank()
                    return@Button
                }
                safely {
                    val r = reports.createManual(
                        CreateIssueRequest(
                            p.id, title.value, description.value, severity.value ?: Severity.MEDIUM,
                            appVersion.value, os.value, repro.value, run.value,
                        )
                    )
                    info("Issue #${r.id} created in ${r.project}")
                    dialog.close()
                    onCreated()
                }
            }.apply { addThemeVariants(ButtonVariant.LUMO_PRIMARY) },
        )
        dialog.open()
        title.focus()
    }
}
