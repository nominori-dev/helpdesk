package com.nominori.helpdesk.report.ui

import com.nominori.helpdesk.report.service.ReportPipelineGateway
import com.nominori.helpdesk.project.dto.ProjectDto
import com.nominori.helpdesk.project.service.ProjectService
import com.nominori.helpdesk.report.dto.ReportRow
import com.nominori.helpdesk.report.dto.WorkflowStatus
import com.nominori.helpdesk.report.service.ReportService
import com.nominori.helpdesk.ui.MainLayout
import com.nominori.helpdesk.ui.badge
import com.nominori.helpdesk.ui.safely
import com.vaadin.flow.component.Component
import com.vaadin.flow.component.button.Button
import com.vaadin.flow.component.button.ButtonVariant
import com.vaadin.flow.component.combobox.ComboBox
import com.vaadin.flow.component.dnd.DragSource
import com.vaadin.flow.component.dnd.DropTarget
import com.vaadin.flow.component.html.Div
import com.vaadin.flow.component.html.Span
import com.vaadin.flow.component.icon.VaadinIcon
import com.vaadin.flow.component.orderedlayout.FlexComponent
import com.vaadin.flow.component.orderedlayout.HorizontalLayout
import com.vaadin.flow.component.orderedlayout.VerticalLayout
import com.vaadin.flow.router.PageTitle
import com.vaadin.flow.router.Route
import jakarta.annotation.security.PermitAll

/**
 * Optional board view: issues grouped by workflow status, for one project or all of them.
 * Cards can be dragged between columns; the arrow buttons do the same without a mouse.
 */
@Route("board", layout = MainLayout::class)
@PageTitle("Board | Helpdesk")
@PermitAll
class KanbanView(
    private val reports: ReportService,
    projects: ProjectService,
    pipeline: ReportPipelineGateway,
) : VerticalLayout() {

    private val projectFilter = ComboBox<ProjectDto>("Project")
    private val board = Div()
    private val detail = ReportDetailDialog(reports, projects, pipeline) { load() }
    private val newIssue = NewIssueDialog(reports, projects) { load() }

    init {
        setSizeFull()
        projectFilter.apply {
            setItems(projects.list())
            setItemLabelGenerator { it.name }
            placeholder = "All projects"
            isClearButtonVisible = true
            addValueChangeListener { load() }
        }
        add(HorizontalLayout(
            projectFilter,
            Button("Refresh", VaadinIcon.REFRESH.create()) { load() },
            Button("New issue", VaadinIcon.PLUS.create()) { newIssue.open(projectFilter.value) }
                .apply { addThemeVariants(ButtonVariant.LUMO_PRIMARY) },
        ).apply { defaultVerticalComponentAlignment = FlexComponent.Alignment.END })

        board.style.set("display", "flex").set("gap", "var(--lumo-space-m)").set("align-items", "stretch")
            .set("overflow-x", "auto").set("flex", "1").set("width", "100%").set("min-height", "0")
        add(board)
        expand(board)
        load()
    }

    private fun load() {
        val rows = reports.board(projectFilter.value?.id).groupBy { it.workflowStatus }
        board.removeAll()
        WorkflowStatus.entries.forEach { status -> board.add(column(status, rows[status].orEmpty())) }
    }

    private fun move(reportId: Long, status: WorkflowStatus) = safely {
        reports.moveToWorkflow(reportId, status)
        load()
    }

    private fun column(status: WorkflowStatus, items: List<ReportRow>): Component {
        val column = Div().apply {
            addClassName("hd-col")
            style.set("--hd-col", workflowColor(status))
            style.set("flex", "1 1 260px").set("min-width", "260px").set("display", "flex")
                .set("flex-direction", "column").set("gap", "var(--lumo-space-s)")
                .set("padding", "var(--lumo-space-s)").set("border-radius", "var(--lumo-border-radius-l)")
                .set("background", "var(--lumo-contrast-5pct)").set("overflow-y", "auto")
        }
        column.add(HorizontalLayout(Div().apply { addClassName("hd-dot") }, Span(status.label).apply { style.set("font-weight", "600") }, badge("${items.size}", "contrast")).apply {
            defaultVerticalComponentAlignment = FlexComponent.Alignment.CENTER
            style.set("padding", "var(--lumo-space-xs)")
        })
        items.forEach { column.add(card(it)) }

        DropTarget.create(column).addDropListener { e ->
            e.dragData.ifPresent { id -> (id as? Long)?.let { move(it, status) } }
        }
        return column
    }

    private fun card(row: ReportRow): Component {
        val statuses = WorkflowStatus.entries
        val index = statuses.indexOf(row.workflowStatus)
        val title = Span("#${row.id} ${row.title}").apply {
            style.set("font-weight", "500").set("cursor", "pointer").set("overflow-wrap", "anywhere")
            element.addEventListener("click") { detail.open(row.id) }
        }
        val prev = Button(VaadinIcon.ARROW_LEFT.create()) { move(row.id, statuses[index - 1]) }.apply {
            addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL); isEnabled = index > 0
            element.setAttribute("aria-label", "Move to previous column")
        }
        val next = Button(VaadinIcon.ARROW_RIGHT.create()) { move(row.id, statuses[index + 1]) }.apply {
            addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL); isEnabled = index < statuses.lastIndex
            element.setAttribute("aria-label", "Move to next column")
        }
        val meta = HorizontalLayout(
            badge(row.severity.name, severityTheme(row.severity)),
            Span(row.project).apply { style.set("font-size", "var(--lumo-font-size-s)").set("color", "var(--lumo-secondary-text-color)") },
        ).apply { defaultVerticalComponentAlignment = FlexComponent.Alignment.CENTER; isSpacing = true }
        val actions = HorizontalLayout(prev, next).apply { isSpacing = false }

        val card = Div(title, meta, actions).apply {
            addClassNames("hd-card", "hd-sev-${row.severity.name.lowercase()}")
            style.set("background", "var(--lumo-base-color)").set("border-radius", "var(--lumo-border-radius-m)")
                .set("box-shadow", "var(--lumo-box-shadow-xs)").set("padding", "var(--lumo-space-s)")
                .set("display", "flex").set("flex-direction", "column").set("gap", "var(--lumo-space-xs)")
        }
        DragSource.create(card).dragData = row.id
        return card
    }
}
