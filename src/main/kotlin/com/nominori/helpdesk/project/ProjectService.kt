package com.nominori.helpdesk.project

import com.nominori.helpdesk.pipeline.PipelineStepRepository
import com.nominori.helpdesk.report.BugReportRepository
import com.nominori.helpdesk.report.ReportStatus
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.stereotype.Component
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

object ApiKeys {
    private val random = SecureRandom()

    fun generate(): String {
        val bytes = ByteArray(32).also(random::nextBytes)
        return "hd_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    /** Keys are high-entropy random values, so a fast SHA-256 digest is sufficient (and allows indexed lookup). */
    fun hash(key: String): String =
        MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
}

/** A project together with its plaintext API key. The key is only available at creation/rotation time. */
data class IssuedKey(val project: Project, val apiKey: String)

@Service
class ProjectService(
    private val projects: ProjectRepository,
    private val reports: BugReportRepository,
    private val steps: PipelineStepRepository,
) {

    fun list(): List<Project> = projects.findAll().sortedBy { it.name.lowercase() }

    fun findByApiKey(key: String): Project? = projects.findByApiKeyHash(ApiKeys.hash(key))

    fun default(): Project = projects.findByIsDefaultTrue() ?: error("Default project missing")

    fun findByName(name: String): Project? = projects.findByNameIgnoreCase(name.trim())

    @Transactional
    fun create(name: String, isDefault: Boolean = false): IssuedKey {
        val n = name.trim()
        require(n.isNotEmpty()) { "Project name required" }
        require(projects.findByNameIgnoreCase(n) == null) { "Project already exists" }
        val key = ApiKeys.generate()
        val p = projects.save(Project(n, isDefault, ApiKeys.hash(key)))
        return IssuedKey(p, key)
    }

    @Transactional
    fun rotateKey(id: Long): IssuedKey {
        val p = projects.findById(id).orElseThrow()
        val key = ApiKeys.generate()
        p.apiKeyHash = ApiKeys.hash(key)
        return IssuedKey(p, key)
    }

    /** Deleting a project removes its pipeline and moves its reports to the Default project for manual handling. */
    @Transactional
    fun delete(id: Long) {
        val p = projects.findById(id).orElseThrow()
        require(!p.isDefault) { "Default project cannot be deleted" }
        reports.moveAll(p, default(), ReportStatus.MANUAL)
        steps.deleteByProjectId(id)
        projects.delete(p)
    }
}

@Component
class DefaultProjectInitializer(
    private val projects: ProjectRepository,
    private val service: ProjectService,
    @Value("\${helpdesk.default-project-name:Default}") private val name: String,
) : ApplicationRunner {
    override fun run(args: ApplicationArguments) {
        if (projects.findByIsDefaultTrue() == null) service.create(name, isDefault = true)
    }
}
