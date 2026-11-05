package com.nominori.helpdesk.security.ui

import com.vaadin.flow.component.orderedlayout.FlexComponent
import com.vaadin.flow.component.html.Div
import com.vaadin.flow.component.html.H1
import com.vaadin.flow.component.html.Span
import com.vaadin.flow.component.icon.VaadinIcon
import com.vaadin.flow.component.login.LoginForm
import com.vaadin.flow.component.orderedlayout.VerticalLayout
import com.vaadin.flow.router.BeforeEnterEvent
import com.vaadin.flow.router.BeforeEnterObserver
import com.vaadin.flow.router.PageTitle
import com.vaadin.flow.router.Route
import com.vaadin.flow.server.auth.AnonymousAllowed

@Route("login")
@PageTitle("Login | Helpdesk")
@AnonymousAllowed
class LoginView : VerticalLayout(), BeforeEnterObserver {
    private val form = LoginForm()

    init {
        setSizeFull()
        justifyContentMode = FlexComponent.JustifyContentMode.CENTER
        alignItems = FlexComponent.Alignment.CENTER
        addClassName("hd-login")
        form.action = "login"
        form.isForgotPasswordButtonVisible = false
        val logo = Div(VaadinIcon.BUG.create().apply { setSize("34px") }).apply {
            addClassName("hd-logo")
            style.set("width", "64px").set("height", "64px").set("border-radius", "18px")
        }
        val title = H1("Helpdesk").apply { style.set("margin", "0") }
        val subtitle = Span("Bug reports, triaged and routed").apply { style.set("color", "var(--lumo-secondary-text-color)") }
        add(logo, title, subtitle, form)
    }

    override fun beforeEnter(event: BeforeEnterEvent) {
        form.isError = event.location.queryParameters.parameters.containsKey("error")
    }
}
