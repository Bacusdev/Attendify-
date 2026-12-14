package com.attendify.pro.data.local

import android.content.Context
import com.attendify.pro.core.UserProfile
import java.util.UUID

/** Non-secret local state. No passwords or Firebase private keys are stored here. */
class LocalPrefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("attendify", Context.MODE_PRIVATE)

    val deviceId: String
        get() = sp.getString("deviceId", null) ?: UUID.randomUUID().toString().also { sp.edit().putString("deviceId", it).apply() }

    var deviceRegistered: Boolean
        get() = sp.getBoolean("registered", false)
        set(v) = sp.edit().putBoolean("registered", v).apply()
    var deviceRevoked: Boolean
        get() = sp.getBoolean("revoked", false)
        set(v) = sp.edit().putBoolean("revoked", v).apply()
    var deviceName: String
        get() = sp.getString("deviceName", "") ?: ""
        set(v) = sp.edit().putString("deviceName", v).apply()
    var deviceSection: String
        get() = sp.getString("deviceSection", "") ?: ""
        set(v) = sp.edit().putString("deviceSection", v).apply()
    var lastSyncMillis: Long
        get() = sp.getLong("lastSync", 0L)
        set(v) = sp.edit().putLong("lastSync", v).apply()

    var profile: UserProfile?
        get() {
            val uid = sp.getString("uid", null) ?: return null
            return UserProfile(
                uid, sp.getString("email", "") ?: "", sp.getString("role", "") ?: "",
                sp.getString("schoolId", "") ?: "",
                (sp.getString("sections", "") ?: "").split("|").filter { it.isNotBlank() }
            )
        }
        set(p) {
            val e = sp.edit()
            if (p == null) { e.remove("uid").remove("email").remove("role").remove("schoolId").remove("sections") }
            else e.putString("uid", p.uid).putString("email", p.email).putString("role", p.role)
                .putString("schoolId", p.schoolId).putString("sections", p.sections.joinToString("|"))
            e.apply()
        }
}
