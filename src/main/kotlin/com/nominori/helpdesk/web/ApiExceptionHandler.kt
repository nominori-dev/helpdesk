package com.nominori.helpdesk.web

import org.springframework.data.core.PropertyReferenceException
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.HttpStatusCode
import org.springframework.http.ProblemDetail
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.context.request.WebRequest
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler

/** One field-level validation problem, listed under `errors` of a 400 ProblemDetail. */
data class FieldProblem(val field: String, val message: String)

/**
 * RFC 9457 ProblemDetail responses for every controller (ADR-0002).
 *
 * Service conventions map to statuses: `NoSuchElementException` → 404, `IllegalArgumentException` (`require`) → 400,
 * `IllegalStateException` (`check`/`error`) → 409. Security exceptions are deliberately not handled here so Spring
 * Security keeps answering 401/403.
 */
@RestControllerAdvice
class ApiExceptionHandler : ResponseEntityExceptionHandler() {

    override fun handleMethodArgumentNotValid(
        ex: MethodArgumentNotValidException,
        headers: HttpHeaders,
        status: HttpStatusCode,
        request: WebRequest,
    ): ResponseEntity<Any>? {
        val body = ex.body.apply {
            detail = "Validation failed"
            setProperty("errors", ex.bindingResult.fieldErrors.map { FieldProblem(it.field, it.defaultMessage ?: "invalid") })
        }
        return handleExceptionInternal(ex, body, headers, status, request)
    }

    @ExceptionHandler(NoSuchElementException::class)
    fun notFound(ex: NoSuchElementException) = problem(HttpStatus.NOT_FOUND, ex.message ?: "Not found")

    @ExceptionHandler(IllegalArgumentException::class, PropertyReferenceException::class)
    fun badRequest(ex: RuntimeException) = problem(HttpStatus.BAD_REQUEST, ex.message ?: "Bad request")

    @ExceptionHandler(IllegalStateException::class)
    fun conflict(ex: IllegalStateException) = problem(HttpStatus.CONFLICT, ex.message ?: "Conflict")

    private fun problem(status: HttpStatus, detail: String): ProblemDetail = ProblemDetail.forStatusAndDetail(status, detail)
}
