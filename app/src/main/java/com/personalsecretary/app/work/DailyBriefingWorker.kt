package com.personalsecretary.app.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.personalsecretary.app.MainActivity
import com.personalsecretary.app.R
import com.personalsecretary.app.data.ExecutiveAnalyticsEngine
import com.personalsecretary.app.data.ExecutiveSnapshot
import com.personalsecretary.app.data.SecretaryDatabase
import com.personalsecretary.app.data.SecretaryProfile
import com.personalsecretary.app.data.TransactionRecord
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale
import java.util.concurrent.TimeUnit

class DailyBriefingWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val db = SecretaryDatabase(applicationContext)
        return withResourceCleanup(db, { it.close() }) {
            val profile = db.loadProfile()

            // Refresh Day Book from Google Sheets silently if auto-sync is enabled
            DayBookAutoSyncWorker.syncDayBookIfConfigured(
                db = db,
                profile = profile,
                minIntervalMs = 15L * 60L * 1000L
            )

            val transactions = db.loadTransactions()
            val snapshot = ExecutiveAnalyticsEngine.computeSnapshot(
                transactions = transactions,
                ssf = db.loadSsfSummary(),
                earnings = db.loadEarnings(),
                hygiene = db.loadHygieneReport(),
                profile = profile
            )

            val cur = profile.currencySymbol

            // Notification 1: Financial Check-In -> opens Today
            val summary = buildString {
                append("Balance ${ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.debitBalance)}")
                if (snapshot.yesterdaySpend > 0.0) {
                    append(" · Yesterday ${ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.yesterdaySpend)}")
                }
                if (snapshot.currentMonthExpense > 0.0) {
                    append(" · Month ${snapshot.budgetUsedPercent.toInt()}% of budget")
                }
                if (snapshot.creditCardBalance != 0.0) {
                    append(" · CC ${ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.creditCardBalance)}")
                }
            }
            postNotification(
                database = db,
                channelId = CHANNEL_BRIEFING,
                channelName = "Clara Briefings",
                channelDesc = "Scheduled financial and cash-flow check-ins",
                importance = NotificationManager.IMPORTANCE_DEFAULT,
                notifId = NOTIF_ID_BRIEFING,
                targetTab = MainActivity.TAB_BRIEFING,
                title = "${profile.secretaryName} · Financial Check-In",
                body = summary
            )

            // Notification 2: Proactive Spending Advice -> opens Finances
            val spendingAlert = buildSpendingCoachAlert(snapshot, profile, transactions)
            if (spendingAlert != null) {
                postNotification(
                    database = db,
                    channelId = CHANNEL_SPENDING,
                    channelName = "Spending & Clarity Alerts",
                    channelDesc = "Habit alerts, budget pace coaching, SSF reminders, and uncategorized entry prompts",
                    importance = NotificationManager.IMPORTANCE_HIGH,
                    notifId = NOTIF_ID_SPENDING,
                    targetTab = MainActivity.TAB_FINANCES,
                    title = spendingAlert.first,
                    body = spendingAlert.second
                )
            }

            Result.success()
        }
    }

    private fun buildSpendingCoachAlert(
        snapshot: ExecutiveSnapshot,
        profile: SecretaryProfile,
        transactions: List<TransactionRecord>
    ): Pair<String, String>? {
        val cur = profile.currencySymbol
        val parts = mutableListOf<String>()

        if (snapshot.tobaccoAlcohol7d >= 200.0 || snapshot.tobaccoAlcohol30d >= 1200.0) {
            parts += "Tobacco & Alcohol hit ${ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.tobaccoAlcohol7d)} (7d) / ${ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.tobaccoAlcohol30d)} (30d) — cutting back 40% strengthens your monthly savings."
        }
        if (snapshot.dailyBudgetAllowance > 0.0 && snapshot.avgDailySpend7d > snapshot.dailyBudgetAllowance * 1.15) {
            parts += "7-day daily avg is ${ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.avgDailySpend7d)}/day vs. your ${ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.dailyBudgetAllowance)}/day cap — aim for a low-spend reset day."
        }
        if (snapshot.budgetUsedPercent >= 85.0 && snapshot.currentMonthExpense > 0.0) {
            parts += "Active month spend is at ${snapshot.budgetUsedPercent.toInt()}% of your ${ExecutiveAnalyticsEngine.formatMoney(cur, profile.monthlySpendBudget)} budget — pause non-essential outflows."
        }
        snapshot.ssfPayoffPlan?.let { ssfPlan ->
            if (ssfPlan.daysToAshadEnd <= 60 || ssfPlan.currentAccruedInterest >= 4000.0) {
                parts += "SSF Loan (${String.format(Locale.US, "%.2f", ssfPlan.annualLoanRatePct)}% p.a.): clear ${ExecutiveAnalyticsEngine.formatMoney(cur, ssfPlan.projectedInterestByAshadEnd)} interest by ${ssfPlan.nextAshadEndIso} (or pay ${ExecutiveAnalyticsEngine.formatMoney(cur, ssfPlan.selectedScenario.monthlyPayment)}/mo to clear in ${ssfPlan.selectedScenario.months}m)."
            }
        }
        if (snapshot.uncategorizedRecentCount > 0) {
            val latestUncat = transactions
                .filter { it.category.equals("Uncategorized", ignoreCase = true) }
                .maxByOrNull { it.dateIso }
                ?.normalizedDescription
                ?.take(28)
                ?.takeIf { it.isNotBlank() }
                ?.let { " (e.g. '$it')" }
                .orEmpty()
            parts += "${snapshot.uncategorizedRecentCount} recent entries (${ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.uncategorizedRecentAmount)})$latestUncat are uncategorized — tap to clarify what you spent/received."
        } else if (snapshot.hygieneReport.balanceAnomalies.isNotEmpty()) {
            val gap = snapshot.hygieneReport.balanceAnomalies.last()
            parts += "Missing income/expense gap of ${ExecutiveAnalyticsEngine.formatSignedMoney(cur, gap.difference)} detected on ${gap.dateIso} — tap to update."
        }

        if (parts.isEmpty()) return null
        val title = when {
            snapshot.tobaccoAlcohol7d >= 200.0 || snapshot.tobaccoAlcohol30d >= 1200.0 ->
                "${profile.secretaryName} · Spending & Habit Advice"
            snapshot.uncategorizedRecentCount > 0 ->
                "${profile.secretaryName} · Clarify Recent Spending Details"
            else ->
                "${profile.secretaryName} · Monthly Budget Alert"
        }
        return title to parts.joinToString(" ")
    }

    private suspend fun postNotification(
        database: SecretaryDatabase,
        channelId: String,
        channelName: String,
        channelDesc: String,
        importance: Int,
        notifId: Int,
        targetTab: String,
        title: String,
        body: String
    ) {
        val localTime = LocalTime.now()
        if (isDailyBriefingQuietHours(localTime)) return
        val fingerprint = dailyBriefingAlertFingerprint(title, body, LocalDate.now())
        val fingerprintKey = "daily_briefing_alert_$notifId"
        val previousFingerprint = database.getStringValue(fingerprintKey)
        if (!shouldPostDailyBriefingAlert(localTime, fingerprint, previousFingerprint)) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(channelId, channelName, importance).apply {
            description = channelDesc
        }
        nm.createNotificationChannel(channel)

        val openIntent = Intent(applicationContext, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_OPEN_TAB, targetTab)
        }
        val contentPi = PendingIntent.getActivity(
            applicationContext,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val priority = if (importance >= NotificationManager.IMPORTANCE_HIGH) {
            NotificationCompat.PRIORITY_HIGH
        } else {
            NotificationCompat.PRIORITY_DEFAULT
        }

        val notif = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(priority)
            .setContentIntent(contentPi)
            .setAutoCancel(true)
            .build()

        val posted = runCatching {
            NotificationManagerCompat.from(applicationContext).notify(notifId, notif)
        }.isSuccess
        if (posted) database.putStringValue(fingerprintKey, fingerprint)
    }

    companion object {
        private const val CHANNEL_BRIEFING = "executive_briefings"
        private const val CHANNEL_SPENDING = "spending_coach_alerts"
        private const val NOTIF_ID_BRIEFING = 4102
        private const val NOTIF_ID_SPENDING = 4103
        private const val WORK_NAME = "personal_secretary_periodic_briefing"

        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<DailyBriefingWorker>(6, TimeUnit.HOURS)
                .setConstraints(dailyBriefingNetworkConstraints())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                req
            )
        }

        fun runNow(context: Context) {
            val req = OneTimeWorkRequestBuilder<DailyBriefingWorker>()
                .setConstraints(dailyBriefingNetworkConstraints())
                .build()
            WorkManager.getInstance(context).enqueue(req)
        }
    }
}
