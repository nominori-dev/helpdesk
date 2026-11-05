package com.nominori.helpdesk.report.ui

import com.nominori.helpdesk.pipeline.service.PipelineService
import com.nominori.helpdesk.project.dto.ProjectDto
import com.nominori.helpdesk.project.service.ProjectService
import com.nominori.helpdesk.report.model.ReportSource
import com.nominori.helpdesk.report.model.WorkflowStatus
import com.nominori.helpdesk.report.service.ReportService
import com.nominori.helpdesk.ui.badge
import com.nominori.helpdesk.ui.confirm
import com.nominori.helpdesk.ui.error
import com.nominori.helpdesk.ui.info
import com.nominori.helpdesk.ui.safely
import com.vaadin.flow.component.button.Button
import com.vaadin.flow.component.button.ButtonVariant
import com.vaadin.flow.component.combobox.ComboBox
import com.vaadin.flow.component.details.Details
import com.vaadin.flow.component.dialog.Dialog
import com.vaadin.flow.component.grid.Grid
import com.vaadin.flow.component.html.H4
import com.vaadin.flow.component.html.Span
import com.vaadin.flow.component.icon.VaadinIcon
import com.vaadin.flow.component.markdown.Markdown
import com.vaadin.flow.component.orderedlayout.FlexComponent
import com.vaadin.flow.component.orderedlayout.HorizontalLayout
import com.vaadin.flow.component.orderedlayout.VerticalLayout
import com.vaadin.flow.component.textfield.TextArea
import com.nominori.helpdesk.pipeline.dto.StepExecutionDto

/** Shared by the reports list and the kanban board. [onChanged] is called whenever data was modified. */
class ReportDetailDialog(
    private val reports: ReportService,
    private val projects: ProjectService,
    private val pipeline: PipelineService,
    private val onChanged: () -> Unit,
) {
    fun open(id: Long) {
        val r = reports.detail(id) ?: return onChanged()
        val dialog = Dialog().apply {
            headerTitle = "#${r.id} · ${r.title.take(80)}"
            width = "900px"
            maxWidth = "95vw"
        }
        val content = VerticalLayout().apply { isPadding = false }
        content.add(
            HorizontalLayout(
                badge(r.status.name, statusTheme(r.status)),
                badge(r.severity.name, severityTheme(r.severity)),
                Span("Project: ${r.project.name}"),
                Span("Received: ${timeFormat.format(r.receivedAt)}"),
                Span(if (r.source == ReportSource.MANUAL) "Entered manually" else "Received via API"),
            ).apply { defaultVerticalComponentAlignment = FlexComponent.Alignment.CENTER }
        )
        val workflow = ComboBox<WorkflowStatus>("Workflow status").apply {
            setItems(WorkflowStatus.entries)
            setItemLabelGenerator { it.label }
            isAllowCustomValue = false
            value = r.workflowStatus
            addValueChangeListener { e ->
                if (e.isFromClient && e.value != null) safely {
                    reports.moveToWorkflow(id, e.value); info("Moved to ${e.value.label}"); onChanged()
                }
            }
        }
        content.add(workflow)
        if (r.originalProjectName != null && !r.originalProjectName.equals(r.project.name, ignoreCase = true)) {
            content.add(Span("Reported project name: ${r.originalProjectName}"))
        }
        content.add(H4("Anonymised summary (this is what leaves the system)"), Markdown(r.summaryMarkdown.orEmpty()))

        val raw = buildString {
            appendLine("Title: ${r.title}")
            r.appVersion?.let { appendLine("App version: $it") }
            r.os?.let { appendLine("OS: $it") }
            r.description?.let { appendLine("\nDescription:\n$it") }
            r.reproSteps?.let { appendLine("\nReproduction steps:\n$it") }
            r.stackTrace?.let { appendLine("\nStack trace:\n$it") }
            r.metadata?.let { appendLine("\nMetadata:\n$it") }
        }
        content.add(Details("Raw report (not anonymised)", TextArea().apply {
            value = raw
            isReadOnly = true
            setWidthFull()
            maxHeight = "320px"
        }))

        content.add(H4("Pipeline executions"))
        val execGrid = Grid<StepExecutionDto>().apply {
            addColumn { timeFormat.format(it.startedAt) }.setHeader("When").setFlexGrow(0).setWidth("170px")
            addColumn { it.stepType.label }.setHeader("Step").setFlexGrow(0).setWidth("170px")
            addComponentColumn {
                badge(it.status.name, when (it.status.name) { "SUCCESS" -> "success"; "FAILED" -> "error"; else -> "contrast" })
            }.setHeader("Result").setFlexGrow(0)
            addColumn { listOfNotNull(it.message, it.resultUrl).joinToString(" — ") }.setHeader("Details").setFlexGrow(2)
            setItems(pipeline.executions(id))
            height = "200px"
        }
        content.add(execGrid)

        val target = ComboBox<ProjectDto>("Attach to project").apply {
            setItems(projects.list())
            setItemLabelGenerator { it.name }
        }
        val attach = Button("Attach & run pipeline") {
            val p = target.value ?: return@Button error("Choose a project first")
            safely { reports.assign(id, p.id); info("Attached to ${p.name}"); dialog.close(); onChanged() }
        }
        content.add(HorizontalLayout(target, attach).apply {
            defaultVerticalComponentAlignment = FlexComponent.Alignment.END
        })

        dialog.add(content)
        if (!r.project.isDefault) {
            dialog.footer.add(Button("Re-run pipeline", VaadinIcon.PLAY.create()) {
                pipeline.rerun(id); info("Pipeline started"); dialog.close()
            })
        }
        dialog.footer.add(
            Button("Delete") {
                confirm("Delete report #$id?", "This cannot be undone.") { reports.delete(id); dialog.close(); onChanged() }
            }.apply { addThemeVariants(ButtonVariant.LUMO_ERROR, ButtonVariant.LUMO_TERTIARY) },
            Button("Close") { dialog.close(); onChanged() }.apply { addThemeVariants(ButtonVariant.LUMO_PRIMARY) },
        )
        dialog.open()
    }
}
