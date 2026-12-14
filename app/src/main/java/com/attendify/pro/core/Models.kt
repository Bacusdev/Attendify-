package com.attendify.pro.core

import java.time.LocalTime

object Session { const val MORNING = "MORNING"; const val AFTERNOON = "AFTERNOON"; val ALL = listOf(MORNING, AFTERNOON) }
object AttStatus { const val PRESENT = "PRESENT"; const val LATE = "LATE"; const val EXCUSED = "EXCUSED"; const val ABSENT = "ABSENT" }
object Enrollment { const val ENROLLED = "ENROLLED"; const val INACTIVE = "INACTIVE" }
object Roles { const val ADMIN = "ADMIN"; const val TEACHER = "TEACHER" }

data class UserProfile(
    val uid: String, val email: String, val role: String,
    val schoolId: String, val sections: List<String>
)

/** Morning before [afternoonStart], afternoon after. Late cutoffs are per session. */
data class SessionPolicy(
    val afternoonStart: LocalTime = LocalTime.NOON,
    val morningLateAfter: LocalTime = LocalTime.of(7, 30),
    val afternoonLateAfter: LocalTime = LocalTime.of(13, 15)
) {
    fun sessionAt(t: LocalTime): String = if (t.isBefore(afternoonStart)) Session.MORNING else Session.AFTERNOON
    fun statusAt(session: String, t: LocalTime): String {
        val cutoff = if (session == Session.MORNING) morningLateAfter else afternoonLateAfter
        return if (t.isAfter(cutoff)) AttStatus.LATE else AttStatus.PRESENT
    }
}

object Permissions {
    fun canCorrectAttendance(role: String?) = role == Roles.ADMIN
    fun canCloseSession(role: String?) = role == Roles.ADMIN
    fun canRevokeDevice(role: String?) = role == Roles.ADMIN
    fun canDeactivateStudent(role: String?) = role == Roles.ADMIN
    fun canManageStudents(role: String?) = role == Roles.ADMIN || role == Roles.TEACHER
    fun canRecordInSection(p: UserProfile, section: String) =
        p.role == Roles.ADMIN || p.sections.any { it.equals(section, ignoreCase = true) }
}

enum class DeviceDenial { NOT_SIGNED_IN, NOT_REGISTERED, REVOKED }
object DeviceAccess {
    fun check(profile: UserProfile?, registered: Boolean, revoked: Boolean): DeviceDenial? = when {
        profile == null -> DeviceDenial.NOT_SIGNED_IN
        !registered -> DeviceDenial.NOT_REGISTERED
        revoked -> DeviceDenial.REVOKED
        else -> null
    }
}
