package com.nominori.helpdesk.layout.service

import com.nominori.helpdesk.layout.dto.*

/** Layouts every user can select. They cannot be changed; saving changes to one creates the user's own copy. */
internal object BuiltInLayouts {
    const val DEFAULT = "DEFAULT"

    val all: List<LayoutDto> = listOf(
        builtIn(DEFAULT, "Default", "Tabs on top and a centred page.", LayoutSpec()),
        builtIn(
            "SIDEBAR", "Sidebar", "Navigation at the side and a wide page.",
            LayoutSpec(shell = ShellSpec(nav = NavPosition.SIDE, navLabels = NavLabels.ICON_TEXT, width = ContentWidth.WIDE)),
        ),
        builtIn(
            "TRIAGE", "Triage", "As many reports on screen as possible, with filters beside them.",
            LayoutSpec(
                shell = ShellSpec(nav = NavPosition.RAIL, width = ContentWidth.FULL, density = Density.COMPACT, corners = Corners.SHARP),
                reports = ReportsSpec(
                    filters = FiltersPosition.SIDE,
                    order = first(ReportColumn.SEVERITY, ReportColumn.ID, ReportColumn.TITLE, ReportColumn.WORKFLOW),
                ),
                report = ReportDetailSpec(order = first(ReportBlock.STACK_TRACE, ReportBlock.DESCRIPTION, ReportBlock.REPRO_STEPS)),
                projects = ProjectsSpec(CollectionView.LIST),
                telemetry = TelemetrySpec(CollectionView.LIST, ChartSize.SMALL),
            ),
        ),
        builtIn(
            "KANBAN", "Kanban", "Starts on a full-width board with short cards.",
            LayoutSpec(
                shell = ShellSpec(navLabels = NavLabels.ICON_TEXT, width = ContentWidth.FULL, startPage = PageId.BOARD),
                pages = PagesSpec(order = first(PageId.BOARD)),
                board = BoardSpec(hidden = listOf(BoardStatus.CLOSED), hiddenFields = listOf(CardField.STATUS, CardField.AGENT)),
                reports = ReportsSpec(view = ReportsView.CARDS),
            ),
        ),
        builtIn(
            "FOCUS", "Focus", "Roomy and quiet: only reports and the board, one column to read.",
            LayoutSpec(
                shell = ShellSpec(density = Density.SPACIOUS, corners = Corners.SOFT),
                pages = PagesSpec(hidden = listOf(PageId.PROJECTS, PageId.CONNECTIONS, PageId.PLUGINS, PageId.TELEMETRY, PageId.SSH, PageId.USERS)),
                reports = ReportsSpec(view = ReportsView.CARDS, hidden = listOf(ReportColumn.STATUS)),
                board = BoardSpec(view = BoardView.ROWS, hiddenFields = listOf(CardField.STATUS)),
                report = ReportDetailSpec(sidebarPosition = SidebarPosition.BELOW, hidden = listOf(ReportBlock.METADATA)),
            ),
        ),
    )

    fun find(id: String) = all.firstOrNull { it.id == id }

    private fun builtIn(id: String, name: String, description: String, spec: LayoutSpec) =
        LayoutDto(id, name, description, builtIn = true, agent = null, spec = spec)

    private inline fun <reified E : Enum<E>> first(vararg items: E): List<E> = items.toList() + (enumValues<E>().toList() - items.toSet())
}
