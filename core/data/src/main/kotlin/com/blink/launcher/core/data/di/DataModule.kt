package com.blink.launcher.core.data.di

import android.content.Context
import android.content.pm.LauncherApps
import android.os.UserManager
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.dataStoreFile
import androidx.room.Room
import com.blink.launcher.core.data.apps.AppsRepository
import com.blink.launcher.core.data.crash.CrashLog
import com.blink.launcher.core.data.db.BlinkDatabase
import com.blink.launcher.core.data.db.ContactPrefDao
import com.blink.launcher.core.data.db.LaunchEventDao
import com.blink.launcher.core.data.db.OverrideDao
import com.blink.launcher.core.data.db.QueryChoiceDao
import com.blink.launcher.core.data.db.WorkspaceDao
import com.blink.launcher.core.data.dock.DockConfig
import com.blink.launcher.core.data.settings.BlinkSettings
import com.blink.launcher.core.data.settings.JsonSerializer
import com.blink.launcher.core.data.state.AppState
import com.blink.launcher.core.data.widgets.SystemWidgetProviderSource
import com.blink.launcher.core.data.widgets.UserSerials
import com.blink.launcher.core.data.widgets.WidgetProviderSource
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Qualifier
import javax.inject.Singleton

/** Scope for work that outlives any screen (index rebuilds, launch logging). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

@Module
@InstallIn(SingletonComponent::class)
object DataModule {
    @Provides
    @Singleton
    @ApplicationScope
    fun applicationScope(
        @ApplicationContext context: Context,
    ): CoroutineScope =
        // A launcher must not die because one background refresh failed: log it and carry on.
        CoroutineScope(
            SupervisorJob() + Dispatchers.Default +
                CoroutineExceptionHandler { _, error -> CrashLog.recordHandled(context, error) },
        )

    @Provides
    fun launcherApps(
        @ApplicationContext context: Context,
    ): LauncherApps = context.getSystemService(LauncherApps::class.java)

    @Provides
    fun userManager(
        @ApplicationContext context: Context,
    ): UserManager = context.getSystemService(UserManager::class.java)

    @Provides
    @Singleton
    fun database(
        @ApplicationContext context: Context,
    ): BlinkDatabase = Room.databaseBuilder(context, BlinkDatabase::class.java, "blink.db").build()

    @Provides
    fun launchEventDao(db: BlinkDatabase): LaunchEventDao = db.launchEventDao()

    @Provides
    fun queryChoiceDao(db: BlinkDatabase): QueryChoiceDao = db.queryChoiceDao()

    @Provides
    @Singleton
    fun dockStore(
        @ApplicationContext context: Context,
    ): DataStore<DockConfig> =
        DataStoreFactory.create(
            JsonSerializer(DockConfig.serializer(), DockConfig()),
        ) { context.dataStoreFile("dock.json") }

    @Provides
    @Singleton
    fun settingsStore(
        @ApplicationContext context: Context,
    ): DataStore<BlinkSettings> =
        DataStoreFactory.create(JsonSerializer(BlinkSettings.serializer(), BlinkSettings())) {
            context.dataStoreFile("settings.json")
        }

    @Provides
    @Singleton
    fun appStateStore(
        @ApplicationContext context: Context,
    ): DataStore<AppState> =
        DataStoreFactory.create(JsonSerializer(AppState.serializer(), AppState())) {
            context.dataStoreFile("state.json")
        }

    @Provides
    fun workspaceDao(db: BlinkDatabase): WorkspaceDao = db.workspaceDao()

    @Provides
    fun overrideDao(db: BlinkDatabase): OverrideDao = db.overrideDao()

    @Provides
    fun contactPrefDao(db: BlinkDatabase): ContactPrefDao = db.contactPrefDao()
}

/** Seams over system services, so their failures can be simulated in tests. */
@Module
@InstallIn(SingletonComponent::class)
abstract class SystemBindings {
    @Binds
    abstract fun widgetProviders(impl: SystemWidgetProviderSource): WidgetProviderSource

    @Binds
    abstract fun userSerials(impl: AppsRepository): UserSerials
}
