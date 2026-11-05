package com.nominori.helpdesk.ui

import com.nominori.helpdesk.pipeline.PipelineService
import com.nominori.helpdesk.pipeline.PipelineStep
import com.nominori.helpdesk.pipeline.StepType
import com.nominori.helpdesk.project.ProjectRepository
import com.nominori.helpdesk.report.Severity
import com.vaadin.flow.component.AbstractField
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
import com.vaadin.flow.component.textfield.PasswordField
import com.vaadin.flow.component.textfield.TextArea
import com.vaadin.flow.component.textfield.TextField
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
    private val projects: ProjectRepository,
) : VerticalLayout(), HasUrlParameter<Long> {

    private var projectId = 0L
    private val title = H2()
    private val grid = Grid<PipelineStep>()

    init {
        setSizeFull()
        add(
            title,
            Paragraph(
                "Steps run in order when a report is attached to this project. Issue text is the anonymised " +
                    "markdown summary. Later steps can use earlier results, e.g. {{steps.github.url}}."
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
        grid.addColumn { pipeline.describe(it) }.setHeader("Target").setFlexGrow(2)
        grid.addColumn { it.minSeverity?.let { s -> "≥ $s" } ?: "any" }.setHeader("Severity").setFlexGrow(0)
        grid.addColumn { if (it.stopOnFailure) "stop" else "continue" }.setHeader("On failure").setFlexGrow(0)
        grid.addComponentColumn { s ->
            Checkbox(s.enabled).apply { addValueChangeListener { e -> safely { pipeline.setEnabled(s.id!!, e.value) } } }
        }.setHeader("Enabled").setFlexGrow(0)
        grid.addComponentColumn { s ->
            HorizontalLayout(
                Button(VaadinIcon.ARROW_UP.create()) { safely { pipeline.move(s.id!!, -1); load() } },
                Button(VaadinIcon.ARROW_DOWN.create()) { safely { pipeline.move(s.id!!, 1); load() } },
                Button(VaadinIcon.EDIT.create()) { openEditor(s) },
                Button(VaadinIcon.TRASH.create()) {
                    confirm("Delete step?", "Execution history is kept.") { pipeline.delete(s.id!!); load() }
                }.apply { addThemeVariants(ButtonVariant.LUMO_ERROR) },
            )
        }.setHeader("Actions").setFlexGrow(0).setWidth("260px")
        add(grid)
        expand(grid)
    }

    override fun setParameter(event: BeforeEvent, parameter: Long?) {
        val project = parameter?.let { projects.findById(it).orElse(null) }
        if (project == null || project.isDefault) {
            event.forwardTo(ProjectsView::class.java)
            return
        }
        projectId = project.id!!
        title.text = "Pipeline · ${project.name}"
        load()
    }

    private fun load() = grid.setItems(pipeline.list(projectId))

    private fun openEditor(existing: PipelineStep?) {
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
            value = existing?.type ?: StepType.GITHUB
            isEnabled = existing == null
        }
        val form = VerticalLayout().apply { isPadding = false }
        val inputs = LinkedHashMap<String, AbstractField<*, String>>()
        val minSeverity = ComboBox<Severity>("Only run for severity ≥ (optional)").apply {
            setItems(Severity.entries)
            isClearButtonVisible = true
            value = existing?.minSeverity
        }
        val stopOnFailure = Checkbox("Stop the pipeline if this step fails", existing?.stopOnFailure ?: false)
        val enabled = Checkbox("Enabled", existing?.enabled ?: true)

        fun renderFields(t: StepType) {
            form.removeAll()
            inputs.clear()
            val stored = existing?.takeIf { it.type == t }?.let(pipeline::maskedValues).orEmpty()
            for (f in pipeline.fields(t)) {
                val current = stored[f.name]
                val initial = if (f.secret) "" else current ?: f.default
                val ph = if (f.secret && existing != null) "stored — leave blank to keep" else f.placeholder
                val help = if (!f.secret) null else if (existing != null) "Stored encrypted; blank keeps the current value." else "Stored encrypted."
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
                form.add(field as com.vaadin.flow.component.Component)
            }
        }
        type.addValueChangeListener { it.value?.let(::renderFields) }
        renderFields(type.value)

        fun values() = inputs.mapValues { it.value.value.orEmpty() }

        dialog.add(VerticalLayout(type, form, minSeverity, stopOnFailure, enabled).apply { isPadding = false })
        dialog.footer.add(
            Button("Test", VaadinIcon.FLASK.create()) {
                confirm(
                    "Send a test request?",
                    "This performs a REAL call (e.g. creates an issue titled \"[TEST] Sample report\").",
                    "Send test",
                ) {
                    val r = pipeline.test(projectId, existing?.id, type.value, values())
                    if (r.success) info("OK: ${r.message}${r.url?.let { " → $it" }.orEmpty()}") else error("Failed: ${r.message}")
                }
            },
            Button("Cancel") { dialog.close() },
            Button("Save") {
                safely {
                    pipeline.save(
                        projectId, existing?.id, type.value, values(),
                        minSeverity.value, stopOnFailure.value, enabled.value,
                    )
                    dialog.close()
                    load()
                }
            }.apply { addThemeVariants(ButtonVariant.LUMO_PRIMARY) },
        )
        dialog.open()
    }
}
