package com.campussync.app.domain.repository

import com.campussync.app.data.model.College

interface CollegeRepository {
    suspend fun getColleges(): List<College>

    /** One college, used by Safety to read the optional campus security number. */
    suspend fun getCollege(collegeId: String): College?
}
