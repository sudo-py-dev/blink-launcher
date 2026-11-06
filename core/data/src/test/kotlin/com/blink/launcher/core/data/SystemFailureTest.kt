package com.blink.launcher.core.data

import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.BadParcelableException
import android.os.DeadObjectException
import android.os.Looper
import android.os.UserHandle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.blink.launcher.core.data.crash.CrashLog
import com.blink.launcher.core.data.di.DataModule
import com.blink.launcher.core.data.system.onSystemCallFailed
import com.blink.launcher.core.data.system.systemCall
import com.blink.launcher.core.data.widgets.UserSerials
import com.blink.launcher.core.data.widgets.WidgetHostRepository
import com.blink.launcher.core.data.widgets.WidgetProviderSource
import com.blink.launcher.core.model.WidgetProvider
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Android system services fail in ways an emulator rarely shows: Binder buffer overflows on big
 * replies, a service restarting, a profile going away. These tests make the system fail on
 * purpose and check that Blink degrades (empty list, no preview) instead of crashing.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class SystemFailureTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val owner: UserHandle = user(0)
    private val work: UserHandle = user(10)

    /** The user id; UserHandle.getIdentifier is hidden from apps, its hashCode is that id. */
    private fun id(user: UserHandle) = user.hashCode()

    /** UserHandle.of is hidden from apps; tests may reach it. */
    private fun user(id: Int) = UserHandle::class.java.getMethod("of", Int::class.javaPrimitiveType).invoke(null, id) as UserHandle

    @After fun reset() {
        onSystemCallFailed = null
    }

    private fun provider(
        i: Int,
        user: UserHandle,
    ) = AppWidgetProviderInfo().apply {
        provider = ComponentName("pkg$i", "Widget$i")
        val info =
            ActivityInfo().apply {
                packageName = "pkg$i"
                name = "Widget$i"
                nonLocalizedLabel = "Widget $i"
                // The profile is derived from the uid: user id × 100000 + app id.
                applicationInfo = ApplicationInfo().apply { uid = id(user) * 100_000 + 10_000 + i }
            }
        AppWidgetProviderInfo::class.java.getField("providerInfo").set(this, info)
    }

    private inner class FakeSource(
        private val failing: Map<UserHandle, Exception> = emptyMap(),
        private val perProfile: Int = 50,
    ) : WidgetProviderSource {
        val listCalls = AtomicInteger()

        override fun profiles(): List<UserHandle> {
            assertFalse(Looper.getMainLooper().thread === Thread.currentThread(), "profile reads must stay off the UI thread")
            return listOf(owner, work)
        }

        override fun installed(user: UserHandle): List<AppWidgetProviderInfo> {
            assertFalse(Looper.getMainLooper().thread === Thread.currentThread(), "provider reads must stay off the UI thread")
            listCalls.incrementAndGet()
            failing[user]?.let { throw it }
            return (0 until perProfile).map { provider(it, user) }
        }
    }

    private val users =
        object : UserSerials {
            override fun serialOf(user: UserHandle) = id(user).toLong()

            override fun userFor(serial: Long): UserHandle = user(serial.toInt())
        }

    @Test fun manyPreviewsReadTheProviderListOnce() =
        runBlocking {
            // Regression: each preview used to re-read the whole list over Binder, which overflowed
            // the buffer with 150+ widgets and crashed Blink.
            val source = FakeSource()
            val repo = WidgetHostRepository(context, source, users)
            val providers = repo.providers()
            val readsToOpen = source.listCalls.get()
            providers.map { async { repo.preview(it, 96) } }.awaitAll()
            assertEquals(100, providers.size)
            assertEquals(readsToOpen, source.listCalls.get(), "previews must reuse the list read when the picker opened")
        }

    @Test fun binderOverflowOnOneProfileKeepsTheOthers() =
        runBlocking {
            val failures = AtomicInteger()
            onSystemCallFailed = { failures.incrementAndGet() }
            val source =
                FakeSource(
                    failing =
                        mapOf(
                            work to BadParcelableException("Failure retrieving array; only received 102 of 153"),
                        ),
                )
            val providers = WidgetHostRepository(context, source, users).providers()
            assertEquals(50, providers.size)
            assertTrue(failures.get() >= 1, "the failure should be reported, not silently lost")
        }

    @Test fun deadSystemServiceGivesAnEmptyPickerNotACrash() =
        runBlocking {
            val dead = DeadObjectException("Transaction failed on small parcel")
            val source = FakeSource(failing = mapOf(owner to dead, work to dead))
            val repo = WidgetHostRepository(context, source, users)
            assertTrue(repo.providers().isEmpty())
        }

    @Test fun missingProfileSerialSkipsOnlyItsWidgets() =
        runBlocking {
            val disappearingUsers =
                object : UserSerials by users {
                    override fun serialOf(user: UserHandle): Long = if (user == work) -1 else users.serialOf(user)
                }
            val providers = WidgetHostRepository(context, FakeSource(perProfile = 2), disappearingUsers).providers()
            assertEquals(2, providers.size)
            assertTrue(providers.all { it.userSerial == 0L })
        }

    @Test fun profileDiscoveryFailureGivesAnEmptyPicker() =
        runBlocking {
            val source =
                object : WidgetProviderSource {
                    override fun profiles(): List<UserHandle> = throw SecurityException("profiles unavailable")

                    override fun installed(user: UserHandle): List<AppWidgetProviderInfo> = error("must not query providers")
                }
            assertTrue(WidgetHostRepository(context, source, users).providers().isEmpty())
        }

    @Test fun brokenWidgetResourcesGiveNoPreview() =
        runBlocking {
            // The package manager fails while loading a preview (an app updating, broken resources).
            var broken = false
            val failing =
                object : ContextWrapper(context) {
                    override fun getPackageManager(): PackageManager =
                        if (broken) throw IllegalStateException("package changed mid-read") else super.getPackageManager()
                }
            val repo = WidgetHostRepository(failing, FakeSource(perProfile = 5), users)
            broken = true
            val widget = WidgetProvider("pkg3/Widget3", 0, "Widget 3", "pkg3", "pkg3", 2, 2, true)
            assertNull(repo.preview(widget, 96))
        }

    @Test fun systemCallKeepsCancellation() {
        assertEquals(7, systemCall(7) { throw SecurityException("profile went away") })
        assertFailsWith<CancellationException> { systemCall(7) { throw CancellationException("cancelled") } }
    }

    @Test fun backgroundFailuresAreLoggedNotFatal() =
        runBlocking {
            CrashLog.entries(context).forEach { it.delete() }
            val scope = DataModule.applicationScope(context)
            scope.launch { throw IllegalStateException("a background refresh failed") }.join()
            // The scope survives and keeps running work.
            var ran = false
            scope.launch { ran = true }.join()
            assertTrue(ran)
            assertEquals(1, CrashLog.entries(context).size)
            assertFalse(
                CrashLog
                    .entries(context)
                    .first()
                    .readText()
                    .isBlank(),
            )
        }
}
