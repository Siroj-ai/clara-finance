package com.personalsecretary.app

import androidx.work.NetworkType
import com.personalsecretary.app.data.AccountType
import com.personalsecretary.app.data.ExecutiveAnalyticsEngine
import com.personalsecretary.app.ui.enumStateName
import com.personalsecretary.app.ui.enumStateSaver
import com.personalsecretary.app.viewmodel.loadOnIoThenApply
import com.personalsecretary.app.viewmodel.runWithBusyFlag
import com.personalsecretary.app.viewmodel.shutdownViewModelResources
import com.personalsecretary.app.work.dailyBriefingAlertFingerprint
import com.personalsecretary.app.work.dailyBriefingNetworkConstraints
import com.personalsecretary.app.work.isDailyBriefingQuietHours
import com.personalsecretary.app.work.shouldPostDailyBriefingAlert
import com.personalsecretary.app.work.withResourceCleanup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import kotlin.coroutines.ContinuationInterceptor

class Wave3RegressionTest {

    @Test
    fun viewModelCleanupUnloadsEngineBeforeClosingDatabase() = runTest {
        val viewModelJob = Job()
        CoroutineScope(viewModelJob).cancel()
        val cleanupDispatcher = UnconfinedTestDispatcher(testScheduler)
        val cleanupScope = CoroutineScope(SupervisorJob() + cleanupDispatcher)
        val events = mutableListOf<String>()

        val cleanup = cleanupScope.launch {
            shutdownViewModelResources(
                unloadGemma = { events += "gemma-unloaded" },
                closeDatabase = { events += "database-closed" }
            )
        }
        cleanup.join()

        assertEquals(listOf("gemma-unloaded", "database-closed"), events)
    }

    @Test
    fun viewModelCleanupClosesDatabaseEvenWhenGemmaUnloadFails() = runTest {
        val events = mutableListOf<String>()
        runCatching {
            shutdownViewModelResources(
                unloadGemma = { error("gemma unload failed") },
                closeDatabase = { events += "database-closed" }
            )
        }

        assertEquals(listOf("database-closed"), events)
    }

    @Test
    fun importLoadReturnsToCallerDispatcherBeforeApplyingCaches() = runTest {
        val mainDispatcher = StandardTestDispatcher(testScheduler)
        val ioDispatcher = UnconfinedTestDispatcher(testScheduler)
        var appliedValue = 0
        var applyDispatcher: ContinuationInterceptor? = null

        val job = launch(mainDispatcher) {
            loadOnIoThenApply(
                ioDispatcher = ioDispatcher,
                load = { 42 },
                applyOnCaller = { value ->
                    appliedValue = value
                    applyDispatcher = currentCoroutineContext()[ContinuationInterceptor]
                }
            )
        }
        runCurrent()
        job.join()

        assertEquals(42, appliedValue)
        assertSame(mainDispatcher, applyDispatcher)
    }

    @Test
    fun briefingBusyFlagResetsOnFailureAndCancellation() = runTest {
        var busy = false
        runCatching {
            runWithBusyFlag(setBusy = { busy = it }) { error("generation failed") }
        }
        assertFalse(busy)

        val job = launch {
            runWithBusyFlag(setBusy = { busy = it }) {
                awaitCancellation()
            }
        }
        runCurrent()
        assertTrue(busy)
        job.cancel()
        job.join()
        assertFalse(busy)
    }

    @Test
    fun briefingStreamingGroundingRejectsUnsupportedFigures() {
        val cleaned = ExecutiveAnalyticsEngine.sanitizeGemmaNumericGlitches(
            raw = "Verified pay is Rs. 50,000. You also have Rs. 900,000 available.",
            referenceText = "Verified Figures\nSalary: Rs. 50,000",
            strictReferenceGrounding = true,
            isStreamingPartial = true
        )
        assertTrue(cleaned.contains("Rs. 50,000"))
        assertFalse(cleaned.contains("900,000"))
    }

    @Test
    fun enumSaveableStateRoundTripsValues() {
        val saver = enumStateSaver(AccountType.entries.toTypedArray(), AccountType.DEBIT)
        val token = enumStateName(AccountType.CREDIT)
        assertEquals(AccountType.CREDIT, saver.restore(token))
        assertEquals(AccountType.DEBIT, saver.restore("removed-tab"))
    }

    @Test
    fun dailyBriefingQuietHoursNetworkConstraintAndAlertDedupAreEnforced() {
        assertTrue(isDailyBriefingQuietHours(LocalTime.of(22, 0)))
        assertTrue(isDailyBriefingQuietHours(LocalTime.of(6, 59)))
        assertFalse(isDailyBriefingQuietHours(LocalTime.of(21, 59)))
        assertFalse(isDailyBriefingQuietHours(LocalTime.of(7, 0)))
        assertEquals(NetworkType.CONNECTED, dailyBriefingNetworkConstraints().requiredNetworkType)

        val today = LocalDate.of(2026, 12, 3)
        val fingerprint = dailyBriefingAlertFingerprint("Clara · Check-In", "Balance Rs. 10,000", today)
        val sameDayFingerprint = dailyBriefingAlertFingerprint("Clara · Check-In", "Balance Rs. 10,000", today)
        val nextDayFingerprint = dailyBriefingAlertFingerprint("Clara · Check-In", "Balance Rs. 10,000", today.plusDays(1))
        assertEquals(fingerprint, sameDayFingerprint)
        assertFalse(fingerprint == nextDayFingerprint)
        assertFalse(shouldPostDailyBriefingAlert(LocalTime.of(22, 15), fingerprint, null))
        assertFalse(shouldPostDailyBriefingAlert(LocalTime.of(8, 0), fingerprint, fingerprint))
        assertTrue(shouldPostDailyBriefingAlert(LocalTime.of(8, 0), fingerprint, null))
        assertTrue(shouldPostDailyBriefingAlert(LocalTime.of(8, 0), "$fingerprint-next", fingerprint))
        assertTrue(shouldPostDailyBriefingAlert(LocalTime.of(8, 0), nextDayFingerprint, fingerprint))
    }

    @Test
    fun workerDatabaseCleanupCompletesOnFailureAndCancellation() = runTest {
        val events = mutableListOf<String>()
        val worker = launch {
            try {
                withResourceCleanup("database", {
                    withContext(kotlinx.coroutines.NonCancellable) {
                        events += "database-closed"
                    }
                }) {
                    events += "sync-started"
                    awaitCancellation()
                }
            } catch (_: CancellationException) {
                events += "worker-cancelled"
            }
        }

        runCurrent()
        worker.cancelAndJoin()
        assertEquals(listOf("sync-started", "database-closed", "worker-cancelled"), events)
    }

    @Test
    fun workerDatabaseResourcesCloseOnSuccessAndFailure() = runTest {
        var closeCount = 0
        val success = withResourceCleanup("db", { closeCount++ }) { "ok" }
        assertEquals("ok", success)
        assertEquals(1, closeCount)

        runCatching {
            withResourceCleanup("db", { closeCount++ }) { error("worker failed") }
        }
        assertEquals(2, closeCount)
    }
}
