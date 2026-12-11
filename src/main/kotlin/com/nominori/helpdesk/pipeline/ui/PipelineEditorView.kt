package com.nominori.helpdesk.pipeline.ui

import com.nominori.helpdesk.connection.dto.ConnectionDto
import com.nominori.helpdesk.connection.service.ConnectionService
import com.nominori.helpdesk.pipeline.dto.StepDto
import com.nominori.helpdesk.pipeline.dto.StepSaveRequest
import com.nominori.helpdesk.pipeline.model.StepType
import com.nominori.helpdesk.pipeline.service.PipelineService
import com.nominori.helpdesk.project.service.ProjectService
import com.nominori.helpdesk.project.ui.ProjectsView
import com.nominori.helpdesk.report.model.Severity
import com.nominori.helpdesk.connection.ui.FieldForm
import com.nominori.helpdesk.ui.MainLayout
import com.nominori.helpdesk.ui.confirm
import com.nominori.helpdesk.ui.error
import com.nominori.helpdesk.ui.info
import com.nominori.helpdesk.ui.safely
import com.vaadin.flow.component.button.Button
import com.vaadin.flow.component.button.ButtonVariant
import com.vaadin.flow.component.checkbox.Checkbox
import com.vaadin.flow.component.combobox.ComboBox
import com.vaadin.flow.component.dialog.Dialog
import com.vaadin.flow.component.grid.Grid
import com.vaadin.flow.component.grid.GridVariant
import com.vaadin.flow.component.html.H2
import com.vaadin.flow.component.html.Paragraph
import com.vaadin.flow.component.icon.VaadinIcon
import com.vaadin.flow.component.orderedlayout.HorizontalLayout
import com.vaadin.flow.component.orderedlayout.VerticalLayout
import com.vaadin.flow.router.BeforeEvent
import com.vaadin.flow.router.HasUrlParameter
import com.vaadin.flow.router.PageTitle
import com.vaadin.flow.router.Route
import jakarta.annotation.security.RolesAllowed

@Route("pipeline", layout = MainLayout::class)
@PageTitle("Pipeline | Helpdesk")
@RolesAllowed("ADMIN")
class PipelineEditorView(
    private val pipeline: PipelineService,
    private val projects: ProjectService,
    private val connections: ConnectionService,
) : VerticalLayout(), HasUrlParameter<Long> {

    private var projectId = 0L
    private val title = H2()
    private val grid = Grid<StepDto>()

    init {
        setSizeFull()
        add(
            title,
            Paragraph(
                "Steps run in order when a report is attached to this project. Each step runs against a connection " +
                    "(see Connections). Issue text is the anonymised markdown summary. Later steps can use earlier " +
                    "results, e.g. {{steps.github.url}}."
            ),
            HorizontalLayout(
                Button("Add step", VaadinIcon.PLUS.create()) { openEditor(null) }
                    .apply { addThemeVariants(ButtonVariant.LUMO_PRIMARY) },
                Button("Back to projects", VaadinIcon.ARROW_LEFT.create()) { ui.ifPresent { it.navigate("projects") } },
            ),
        )
        grid.addThemeVariants(GridVariant.LUMO_ROW_STRIPES)
        grid.addColumn { it.sortOrder }.setHeader("#").setFlexGrow(0).setWidth("60px")
        grid.addColumn { it.type.label }.setHeader("Type").setFlexGrow(1)
        grid.addColumn { it.description }.setHeader("Target").setFlexGrow(2)
        grid.addColumn { it.minSeverity?.let { s -> "≥ $s" } ?: "any" }.setHeader("Severity").setFlexGrow(0)
        grid.addColumn { if (it.stopOnFailure) "stop" else "continue" }.setHeader("On failure").setFlexGrow(0)
        grid.addComponentColumn { s ->
            Checkbox(s.enabled).apply { addValueChangeListener { e -> safely { pipeline.setEnabled(s.id, e.value) } } }
        }.setHeader("Enabled").setFlexGrow(0)
        grid.addComponentColumn { s ->
            HorizontalLayout(
                Button(VaadinIcon.ARROW_UP.create()) { safely { pipeline.move(s.id, -1); load() } },
                Button(VaadinIcon.ARROW_DOWN.create()) { safely { pipeline.move(s.id, 1); load() } },
                Button(VaadinIcon.EDIT.create()) { openEditor(s) },
                Button(VaadinIcon.TRASH.create()) {
                    confirm("Delete step?", "Execution history is kept.") { pipeline.delete(s.id); load() }
                }.apply { addThemeVariants(ButtonVariant.LUMO_ERROR) },
            )
        }.setHeader("Actions").setFlexGrow(0).setWidth("260px")
        add(grid)
        expand(grid)
    }

    override fun setParameter(event: BeforeEvent, parameter: Long?) {
        val project = parameter?.let(projects::get)
        if (project == null || project.isDefault) {
            event.forwardTo(ProjectsView::class.java)
            return
        }
        projectId = project.id
        title.text = "Pipeline · ${project.name}"
        load()
    }

    private fun load() = grid.setItems(pipeline.list(projectId))

    private fun openEditor(existing: StepDto?) {
        val dialog = Dialog().apply {
            headerTitle = if (existing == null) "Add step" else "Edit step"
            width = "720px"
            maxWidth = "95vw"
        }
        val type = ComboBox<StepType>("Type").apply {
            setItems(StepType.entries)
            setItemLabelGenerator { it.label }
            isAllowCustomValue = false
            setWidthFull()
            // New steps start on a type that already has a connection, so the common case needs no switching.
            value = existing?.type ?: StepType.entries.firstOrNull { connections.list(it.connectionType).isNotEmpty() } ?: StepType.GITHUB
            isEnabled = existing == null
        }
        val connection = ComboBox<ConnectionDto>("Connection").apply {
            setItemLabelGenerator { "${it.name} — ${it.summary}" }
            isAllowCustomValue = false
            isRequired = true
            errorMessage = "Choose a connection"
            setWidthFull()
            addValueChangeListener { isInvalid = false }
        }
        val formHolder = VerticalLayout().apply { isPadding = false }
        var form: FieldForm? = null
        val minSeverity = ComboBox<Severity>("Only run for severity ≥ (optional)").apply {
            setItems(Severity.entries)
            isClearButtonVisible = true
            value = existing?.minSeverity
        }
        val stopOnFailure = Checkbox("Stop the pipeline if this step fails", existing?.stopOnFailure ?: false)
        val enabled = Checkbox("Enabled", existing?.enabled ?: true)

        fun render(t: StepType) {
            val options = connections.list(t.connectionType)
            connection.setItems(options)
            connection.value = options.firstOrNull { it.id == existing?.connectionId } ?: options.singleOrNull()
            connection.helperText = if (options.isEmpty()) "No ${t.connectionType.label} connection yet — create one under Connections." else null
            formHolder.removeAll()
            form = FieldForm(pipeline.fields(t), existing?.takeIf { it.type == t }?.values.orEmpty(), existing != null)
                .also { formHolder.add(it.layout) }
        }
        type.addValueChangeListener { it.value?.let(::render) }
        render(type.value)

        fun request() = StepSaveRequest(
            projectId, existing?.id, type.value, connection.value?.id, form!!.values(),
            minSeverity.value, stopOnFailure.value, enabled.value,
        )

        dialog.add(VerticalLayout(type, connection, formHolder, minSeverity, stopOnFailure, enabled).apply { isPadding = false })
        dialog.footer.add(
            Button("Test", VaadinIcon.FLASK.create()) {
                confirm(
                    "Send a test request?",
                    "This performs a REAL call (e.g. creates an issue titled \"[TEST] Sample report\").",
                    "Send test",
                ) {
                    val r = pipeline.test(request())
                    if (r.success) info("OK: ${r.message}${r.url?.let { " → $it" }.orEmpty()}") else error("Failed: ${r.message}")
                }
            },
            Button("Cancel") { dialog.close() },
            Button("Save") {
                if (connection.value == null) { connection.isInvalid = true; return@Button }
                safely { pipeline.save(request()); dialog.close(); load() }
            }.apply { addThemeVariants(ButtonVariant.LUMO_PRIMARY) },
        )
        dialog.open()
    }
}
