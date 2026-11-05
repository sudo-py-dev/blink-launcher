package com.blink.launcher.core.model

/**
 * Identity of one launchable activity for one user profile.
 * [userSerial] is UserManager's serial number: stable across reboots, unlike UserHandle ids.
 */
data class AppKey(
    val packageName: String,
    val className: String,
    val userSerial: Long,
) {
    /** Stable string form for storage: `package/class#serial`. */
    fun flatten(): String = "$packageName/$className#$userSerial"

    companion object {
        fun unflatten(value: String): AppKey? {
            val slash = value.indexOf('/')
            val hash = value.lastIndexOf('#')
            if (slash <= 0 || hash <= slash) return null
            val serial = value.substring(hash + 1).toLongOrNull() ?: return null
            return AppKey(value.substring(0, slash), value.substring(slash + 1, hash), serial)
        }
    }
}
