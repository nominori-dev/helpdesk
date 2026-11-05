package com.nominori.helpdesk.ui

import com.vaadin.flow.component.orderedlayout.FlexComponent
import com.vaadin.flow.component.html.H1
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
        form.action = "login"
        add(H1("Helpdesk"), form)
    }

    override fun beforeEnter(event: BeforeEnterEvent) {
        form.isError = event.location.queryParameters.parameters.containsKey("error")
    }
}
