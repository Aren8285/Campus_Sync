package com.campussync.app.core.util

import com.campussync.app.data.model.College

object EmailDomainValidator {
    // Keep in sync with the Google campus fallback in firestore.rules.
    private val academicDomain = Regex(
        """([a-z0-9]([a-z0-9-]*[a-z0-9])?\.)+(edu|ac\.in|edu\.in|ac\.uk|edu\.au|ac\.nz|ac\.za|edu\.sg|edu\.ca)"""
    )

    fun academicDomainOf(email: String?): String? {
        val parts = email?.trim()?.lowercase()?.split('@') ?: return null
        if (parts.size != 2 || parts[0].isBlank()) return null
        return parts[1].takeIf { academicDomain.matches(it) }
    }

    fun normalizeDomain(value: String): String =
        value.trim().lowercase().removePrefix("@")

    fun collegesForEmail(email: String, registered: List<College>): List<College> {
        val matches = registered.filter { hasValidDomain(email, it.emailDomains) }
        if (matches.isNotEmpty()) return matches
        val domain = academicDomainOf(email) ?: return emptyList()
        if (registered.any { it.id == domain }) return emptyList()
        return listOf(College(id = domain, name = if (domain == "mc.vjti.ac.in") "VJTI" else domain, emailDomains = listOf(domain)))
    }

    fun hasValidDomain(email: String, allowedDomains: List<String>): Boolean {
        val domain = email.trim().substringAfterLast("@", "").lowercase()
        if (domain.isBlank()) return false

        return allowedDomains
            .map(::normalizeDomain)
            .filter { it.isNotBlank() }
            .any { it == domain }
    }
}
