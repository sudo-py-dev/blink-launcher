package com.blink.launcher.core.data.system

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Whether Blink is the default home app, and the system dialog that makes it so. */
@Singleton
class HomeRoleRepository
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) {
        private val roleManager = context.getSystemService(RoleManager::class.java)

        fun isDefaultHome(): Boolean = roleManager.isRoleHeld(RoleManager.ROLE_HOME)

        /** Null when the device has no home role to request (rare, e.g. some managed devices). */
        fun requestDefaultHomeIntent(): Intent? =
            if (roleManager.isRoleAvailable(RoleManager.ROLE_HOME)) {
                roleManager.createRequestRoleIntent(RoleManager.ROLE_HOME)
            } else {
                null
            }
    }
