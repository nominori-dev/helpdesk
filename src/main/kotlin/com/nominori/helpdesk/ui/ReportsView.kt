package com.nominori.helpdesk.ui

import com.nominori.helpdesk.pipeline.PipelineService
import com.nominori.helpdesk.pipeline.StepExecution
import com.nominori.helpdesk.project.Project
import com.nominori.helpdesk.project.ProjectService
import com.nominori.helpdesk.report.ReportRow
import com.nominori.helpdesk.report.ReportService
import com.nominori.helpdesk.report.ReportStatus
import com.nominori.helpdesk.report.Severity
import com.vaadin.flow.component.button.Button
import com.vaadin.flow.component.button.ButtonVariant
import com.vaadin.flow.component.combobox.ComboBox
import com.vaadin.flow.component.details.Details
import com.vaadin.flow.component.dialog.Dialog
import com.vaadin.flow.component.grid.Grid
import com.vaadin.flow.component.grid.GridVariant
import com.vaadin.flow.component.html.H4
import com.vaadin.flow.component.html.Span
import com.vaadin.flow.component.icon.VaadinIcon
import com.vaadin.flow.component.markdown.Markdown
import com.vaadin.flow.component.orderedlayout.FlexComponent
import com.vaadin.flow.component.orderedlayout.HorizontalLayout
import com.vaadin.flow.component.orderedlayout.VerticalLayout
import com.vaadin.flow.component.textfield.TextArea
import com.vaadin.flow.router.PageTitle
import com.vaadin.flow.router.Route
import jakarta.annotation.security.PermitAll
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val timeFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())

private fun statusTheme(s: ReportStatus) = when (s) {
    ReportStatus.NEW -> "contrast"
    ReportStatus.PROCESSING -> ""
    ReportStatus.DONE -> "success"
    ReportStatus.FAILED -> "error"
    ReportStatus.MANUAL -> "warning"
}

private fun severityTheme(s: Severity) = when (s) {
    Severity.LOW -> "contrast"
    Severity.MEDIUM -> ""
    Severity.HIGH -> "warning"
    Severity.CRITICAL -> "error primary"
}

@Route("", layout = MainLayout::class)
@PageTitle("Reports | Helpdesk")
@PermitAll
class ReportsView(
    private val reports: ReportService,
    private val projects: ProjectService,
    private val pipeline: PipelineService,
) : VerticalLayout() {

    private val grid = Grid<ReportRow>()
    private val projectFilter = ComboBox<Project>("Project")
    private val statusFilter = ComboBox<ReportStatus>("Status")
    private var all: List<ReportRow> = emptyList()

    init {
        setSizeFull()
        projectFilter.setItems(projects.list())
        projectFilter.setItemLabelGenerator { it.name }
        projectFilter.isClearButtonVisible = true
        statusFilter.setItems(ReportStatus.entries)
        statusFilter.isClearButtonVisible = true
        projectFilter.addValueChangeListener { applyFilter() }
        statusFilter.addValueChangeListener { applyFilter() }
        val refresh = Button("Refresh", VaadinIcon.REFRESH.create()) { load() }
        add(HorizontalLayout(projectFilter, statusFilter, refresh).apply {
            defaultVerticalComponentAlignment = FlexComponent.Alignment.END
        })

        grid.addThemeVariants(GridVariant.LUMO_ROW_STRIPES)
        grid.addColumn { it.id }.setHeader("#").setFlexGrow(0).setWidth("90px")
        grid.addColumn { it.title }.setHeader("Title").setFlexGrow(3)
        grid.addColumn { it.project }.setHeader("Project").setFlexGrow(1)
        grid.addComponentColumn { badge(it.severity.name, severityTheme(it.severity)) }.setHeader("Severity").setFlexGrow(0)
        grid.addComponentColumn { badge(it.status.name, statusTheme(it.status)) }.setHeader("Status").setFlexGrow(0)
        grid.addColumn { timeFormat.format(it.receivedAt) }.setHeader("Received").setFlexGrow(0).setWidth("180px")
        grid.addItemClickListener { openDetail(it.item.id) }
        add(grid)
        expand(grid)
        load()
    }

    private fun load() {
        all = reports.recent()
        applyFilter()
    }

    private fun applyFilter() {
        val p = projectFilter.value
        val s = statusFilter.value
        grid.setItems(all.filter { (p == null || it.projectId == p.id) && (s == null || it.status == s) })
    }

    private fun openDetail(id: Long) {
        val detail = reports.detail(id) ?: return load()
        val r = detail.report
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
            ).apply { defaultVerticalComponentAlignment = FlexComponent.Alignment.CENTER }
        )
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
        val execGrid = Grid<StepExecution>().apply {
            addColumn { timeFormat.format(it.startedAt) }.setHeader("When").setFlexGrow(0).setWidth("170px")
            addColumn { it.stepType.label }.setHeader("Step").setFlexGrow(0).setWidth("170px")
            addComponentColumn {
                badge(it.status.name, when (it.status.name) { "SUCCESS" -> "success"; "FAILED" -> "error"; else -> "contrast" })
            }.setHeader("Result").setFlexGrow(0)
            addColumn { listOfNotNull(it.message, it.resultUrl).joinToString(" — ") }.setHeader("Details").setFlexGrow(2)
            setItems(detail.executions)
            height = "200px"
        }
        content.add(execGrid)

        val target = ComboBox<Project>("Attach to project").apply {
            setItems(projects.list())
            setItemLabelGenerator { it.name }
        }
        val attach = Button("Attach & run pipeline") {
            val p = target.value ?: return@Button error("Choose a project first")
            safely { reports.assign(id, p.id!!); info("Attached to ${p.name}"); dialog.close(); load() }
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
                confirm("Delete report #$id?", "This cannot be undone.") { reports.delete(id); dialog.close(); load() }
            }.apply { addThemeVariants(ButtonVariant.LUMO_ERROR, ButtonVariant.LUMO_TERTIARY) },
            Button("Close") { dialog.close(); load() }.apply { addThemeVariants(ButtonVariant.LUMO_PRIMARY) },
        )
        dialog.open()
    }
}
