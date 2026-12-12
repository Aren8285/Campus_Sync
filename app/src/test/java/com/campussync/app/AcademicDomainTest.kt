package com.campussync.app

import com.campussync.app.core.util.EmailDomainValidator
import com.campussync.app.data.model.College
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AcademicDomainTest {
    @Test
    fun resolvesNewAcademicCampusesAndPreservesRegisteredCollegeIds() {
        val vjti = College(id = "existing-vjti", name = "VJTI", emailDomains = listOf("mc.vjti.ac.in"))
        val registered = listOf(vjti)
        assertEquals(vjti, EmailDomainValidator.collegesForEmail("student@mc.vjti.ac.in", registered).single())
        assertEquals("another.ac.in", EmailDomainValidator.collegesForEmail("me@another.ac.in", registered).single().id)
        assertTrue(EmailDomainValidator.collegesForEmail("me@gmail.com", registered).isEmpty())
        assertTrue(EmailDomainValidator.collegesForEmail("me@school.edu",
            listOf(College(id = "school.edu", emailDomains = listOf("staff.school.edu")))).isEmpty())
    }

    @Test
    fun keepsTheFullCampusDomain() {
        assertEquals("mc.vjti.ac.in", EmailDomainValidator.academicDomainOf("User@MC.VJTI.AC.IN"))
        assertEquals("students.college.edu", EmailDomainValidator.academicDomainOf("a@students.college.edu"))
    }

    @Test
    fun academicSuffixMustBeAtTheDomainBoundary() {
        listOf("a@gmail.com", "a@college.edu.example.com", "a@notedu", "a@.ac.in", "a@@college.edu")
            .forEach { assertNull(it, EmailDomainValidator.academicDomainOf(it)) }
    }

    @Test
    fun customStudentDomainsRequireAnExactRegistration() {
        val domains = listOf("students.college.example")
        assertTrue(EmailDomainValidator.hasValidDomain("a@students.college.example", domains))
        assertFalse(EmailDomainValidator.hasValidDomain("a@other.college.example", domains))
    }
}
