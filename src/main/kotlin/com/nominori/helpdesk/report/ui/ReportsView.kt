package com.nominori.helpdesk.report.ui

import com.nominori.helpdesk.report.service.ReportPipelineGateway
import com.nominori.helpdesk.project.dto.ProjectDto
import com.nominori.helpdesk.project.service.ProjectService
import com.nominori.helpdesk.report.dto.ReportRow
import com.nominori.helpdesk.report.dto.ReportSource
import com.nominori.helpdesk.report.dto.ReportStatus
import com.nominori.helpdesk.report.dto.WorkflowStatus
import com.nominori.helpdesk.report.service.ReportService
import com.nominori.helpdesk.ui.MainLayout
import com.nominori.helpdesk.ui.badge
import com.vaadin.flow.component.button.Button
import com.vaadin.flow.component.button.ButtonVariant
import com.vaadin.flow.component.combobox.ComboBox
import com.vaadin.flow.component.grid.Grid
import com.vaadin.flow.component.grid.GridSortOrder
import com.vaadin.flow.component.menubar.MenuBar
import com.vaadin.flow.component.menubar.MenuBarVariant
import com.vaadin.flow.component.textfield.TextField
import com.vaadin.flow.data.value.ValueChangeMode
import com.vaadin.flow.data.provider.SortDirection
import com.vaadin.flow.component.grid.GridVariant
import com.vaadin.flow.component.icon.VaadinIcon
import com.vaadin.flow.component.orderedlayout.FlexComponent
import com.vaadin.flow.component.orderedlayout.HorizontalLayout
import com.vaadin.flow.component.orderedlayout.VerticalLayout
import com.vaadin.flow.router.PageTitle
import com.vaadin.flow.router.Route
import jakarta.annotation.security.PermitAll

@Route("", layout = MainLayout::class)
@PageTitle("Reports | Helpdesk")
@PermitAll
class ReportsView(
    private val reports: ReportService,
    private val projects: ProjectService,
    pipeline: ReportPipelineGateway,
) : VerticalLayout() {

    private val grid = Grid<ReportRow>()
    private val projectFilter = ComboBox<ProjectDto>("Project")
    private val statusFilter = ComboBox<ReportStatus>("Pipeline status")
    private val workflowFilter = ComboBox<WorkflowStatus>("Workflow")
    private val search = TextField()
    private var all: List<ReportRow> = emptyList()
    private val detail = ReportDetailDialog(reports, projects, pipeline) { load() }
    private val newIssue = NewIssueDialog(reports, projects) { load() }

    init {
        setSizeFull()
        projectFilter.setItems(projects.list())
        projectFilter.setItemLabelGenerator { it.name }
        statusFilter.setItems(ReportStatus.entries)
        workflowFilter.setItems(WorkflowStatus.entries)
        workflowFilter.setItemLabelGenerator { it.label }
        projectFilter.placeholder = "All projects"
        statusFilter.placeholder = "Any status"
        workflowFilter.placeholder = "Any workflow"
        listOf(projectFilter, statusFilter, workflowFilter).forEach { f ->
            f.isClearButtonVisible = true
            f.addValueChangeListener { applyFilter() }
        }
        val refresh = Button("Refresh", VaadinIcon.REFRESH.create()) { load() }
        val create = Button("New issue", VaadinIcon.PLUS.create()) { newIssue.open(projectFilter.value) }
            .apply { addThemeVariants(ButtonVariant.LUMO_PRIMARY) }
        add(HorizontalLayout(projectFilter, statusFilter, workflowFilter, refresh, create).apply {
            defaultVerticalComponentAlignment = FlexComponent.Alignment.END
        })

        grid.addThemeVariants(GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_COLUMN_BORDERS)
        grid.isColumnReorderingAllowed = true
        grid.isMultiSort = true
        grid.addColumn { it.id }.setKey("id").setHeader("#").setWidth("90px").setFlexGrow(0)
            .setComparator(Comparator.comparing<ReportRow, Long> { it.id })
        grid.addColumn { it.title + if (it.source == ReportSource.MANUAL) "  ✎" else "" }.setKey("title").setHeader("Title")
            .setFlexGrow(3).setWidth("320px").setComparator(Comparator.comparing<ReportRow, String> { it.title.lowercase() })
        grid.addColumn { it.project }.setKey("project").setHeader("Project").setFlexGrow(1)
            .setComparator(Comparator.comparing<ReportRow, String> { it.project.lowercase() })
        grid.addComponentColumn { badge(it.severity.name, severityTheme(it.severity)) }.setKey("severity").setHeader("Severity")
            .setFlexGrow(0).setAutoWidth(true).setComparator(Comparator.comparing<ReportRow, Int> { it.severity.ordinal })
        grid.addComponentColumn { badge(it.workflowStatus.label, workflowTheme(it.workflowStatus)) }.setKey("workflow").setHeader("Workflow")
            .setFlexGrow(0).setAutoWidth(true).setComparator(Comparator.comparing<ReportRow, Int> { it.workflowStatus.ordinal })
        grid.addComponentColumn { badge(it.status.name, statusTheme(it.status)) }.setKey("pipeline").setHeader("Pipeline")
            .setFlexGrow(0).setAutoWidth(true).setComparator(Comparator.comparing<ReportRow, Int> { it.status.ordinal })
        grid.addColumn { timeFormat.format(it.receivedAt) }.setKey("received").setHeader("Received").setFlexGrow(0).setWidth("200px")
            .setComparator(Comparator.comparing<ReportRow, java.time.Instant> { it.receivedAt })
        grid.columns.forEach { it.setResizable(true).setSortable(true) }
        grid.sort(listOf(GridSortOrder(grid.getColumnByKey("received"), SortDirection.DESCENDING)))
        grid.addItemClickListener { detail.open(it.item.id) }

        search.placeholder = "Search title, project, #"
        search.prefixComponent = VaadinIcon.SEARCH.create()
        search.isClearButtonVisible = true
        search.valueChangeMode = ValueChangeMode.LAZY
        search.addValueChangeListener { applyFilter() }
        add(HorizontalLayout(search, columnsMenu()).apply { defaultVerticalComponentAlignment = FlexComponent.Alignment.CENTER })
        add(grid)
        expand(grid)
        load()
    }

    /** Lets the user show/hide columns. */
    private fun columnsMenu(): MenuBar {
        val bar = MenuBar().apply { addThemeVariants(MenuBarVariant.LUMO_TERTIARY) }
        val root = bar.addItem("Columns")
        grid.columns.forEach { col ->
            val item = root.subMenu.addItem(col.headerText ?: col.key) { e -> col.isVisible = e.source.isChecked }
            item.isCheckable = true
            item.isChecked = true
        }
        return bar
    }

    private fun load() {
        all = reports.recent()
        applyFilter()
    }

    private fun applyFilter() {
        val p = projectFilter.value
        val s = statusFilter.value
        val q = search.value.trim().lowercase()
        val w = workflowFilter.value
        grid.setItems(all.filter {
            (p == null || it.projectId == p.id) && (s == null || it.status == s) && (w == null || it.workflowStatus == w) &&
                (q.isEmpty() || it.title.lowercase().contains(q) || it.project.lowercase().contains(q) || it.id.toString() == q)
        })
    }
}
