package com.nominori.helpdesk.layout.dto

enum class PageId { REPORTS, BOARD, PROJECTS, CONNECTIONS, PLUGINS, TELEMETRY, SSH, USERS, SETTINGS }
enum class NavPosition { TOP, SIDE, RAIL }
enum class NavLabels { TEXT, ICON_TEXT }
enum class ContentWidth { NORMAL, WIDE, FULL }
enum class Density { COMPACT, COMFORTABLE, SPACIOUS }
enum class Corners { SHARP, ROUNDED, SOFT }
enum class ReportsView { TABLE, CARDS }
enum class FiltersPosition { TOP, SIDE }
enum class ReportColumn { ID, TITLE, PROJECT, SEVERITY, STATUS, WORKFLOW, RECEIVED }
enum class BoardView { COLUMNS, ROWS }
enum class BoardStatus { OPEN, IN_PROGRESS, RESOLVED, CLOSED }
enum class CardField { ID, SEVERITY, STATUS, AGENT, PROJECT, RECEIVED }
enum class ReportBlock { DESCRIPTION, REPRO_STEPS, STACK_TRACE, SUMMARY, METADATA, DETAILS, PIPELINE, LINKED_ISSUES }
enum class SidebarPosition { RIGHT, LEFT, BELOW }
enum class CollectionView { GRID, LIST }
enum class ChartSize { SMALL, MEDIUM, LARGE }
enum class SettingsSection { PROFILE, APPEARANCE, LAYOUTS, PASSWORD, VAULT, AGENTS }

/**
 * How the web UI is arranged (ADR-0012). Only choices from closed lists: no CSS, markup, URLs or scripts, so a layout
 * can never run code, and the frontend's own responsive components render every combination. The default values are
 * the default layout.
 *
 * Nothing can be removed: every `order` holds all items, and `hidden` only marks some of them. The UI always offers
 * a way to show what is hidden, and hiding is not an access rule.
 *
 * Changing this class: also describe the field in [LayoutCatalog], which validates, merges and documents it.
 */
data class LayoutSpec(
    val shell: ShellSpec = ShellSpec(),
    val pages: PagesSpec = PagesSpec(),
    val reports: ReportsSpec = ReportsSpec(),
    val board: BoardSpec = BoardSpec(),
    val report: ReportDetailSpec = ReportDetailSpec(),
    val projects: ProjectsSpec = ProjectsSpec(),
    val telemetry: TelemetrySpec = TelemetrySpec(),
    val settings: SettingsSpec = SettingsSpec(),
)

data class ShellSpec(
    val nav: NavPosition = NavPosition.TOP,
    val navLabels: NavLabels = NavLabels.TEXT,
    val width: ContentWidth = ContentWidth.NORMAL,
    val density: Density = Density.COMFORTABLE,
    val corners: Corners = Corners.ROUNDED,
    val startPage: PageId = PageId.REPORTS,
)

data class PagesSpec(val order: List<PageId> = PageId.entries, val hidden: List<PageId> = emptyList())

data class ReportsSpec(
    val view: ReportsView = ReportsView.TABLE,
    val filters: FiltersPosition = FiltersPosition.TOP,
    val order: List<ReportColumn> = ReportColumn.entries,
    val hidden: List<ReportColumn> = emptyList(),
)

data class BoardSpec(
    val view: BoardView = BoardView.COLUMNS,
    val order: List<BoardStatus> = BoardStatus.entries,
    val hidden: List<BoardStatus> = emptyList(),
    val hiddenFields: List<CardField> = emptyList(),
)

data class ReportDetailSpec(
    val sidebarPosition: SidebarPosition = SidebarPosition.RIGHT,
    val order: List<ReportBlock> = ReportBlock.entries,
    val sidebar: List<ReportBlock> = listOf(ReportBlock.DETAILS, ReportBlock.PIPELINE, ReportBlock.LINKED_ISSUES),
    val hidden: List<ReportBlock> = emptyList(),
)

data class ProjectsSpec(val view: CollectionView = CollectionView.GRID)

data class TelemetrySpec(val view: CollectionView = CollectionView.GRID, val charts: ChartSize = ChartSize.MEDIUM)

data class SettingsSpec(
    val order: List<SettingsSection> = SettingsSection.entries,
    val hidden: List<SettingsSection> = emptyList(),
)
