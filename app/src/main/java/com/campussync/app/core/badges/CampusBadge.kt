package com.campussync.app.core.badges

/**
 * The badges a college admin can grant by editing `/users/{uid}.badges` in the
 * Firebase console. The app only reads them; clients can never write a badge.
 *
 * `role = "admin"` is separate from badges and is also console-only.
 */
enum class CampusBadge(val wireValue: String, val label: String) {
    VerifiedFaculty("verified_faculty", "Faculty"),
    StudentCouncil("student_council", "Student council"),
    Security("security", "Security"),
    ClassRep("class_rep", "Class rep");

    companion object {
        fun fromWire(value: String): CampusBadge? =
            entries.firstOrNull { it.wireValue == value }

        /** Labels for the badges we know, in the order the profile stores them. */
        fun labels(values: List<String>): List<String> =
            values.mapNotNull { fromWire(it)?.label }
    }
}
