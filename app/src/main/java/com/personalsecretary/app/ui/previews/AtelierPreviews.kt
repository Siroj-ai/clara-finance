package com.personalsecretary.app.ui.previews

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.personalsecretary.app.data.AccountType
import com.personalsecretary.app.data.CashFlowForecastEngine
import com.personalsecretary.app.data.CategorySpend
import com.personalsecretary.app.data.ChatMessage
import com.personalsecretary.app.data.ChatRole
import com.personalsecretary.app.data.DailyExpenseSummary
import com.personalsecretary.app.data.DailySpendStatus
import com.personalsecretary.app.data.ExecutiveInsight
import com.personalsecretary.app.data.ExecutiveSnapshot
import com.personalsecretary.app.data.FinancialHygieneReport
import com.personalsecretary.app.data.ForecastRecommendation
import com.personalsecretary.app.data.GeminiForecastReport
import com.personalsecretary.app.data.InsightDomain
import com.personalsecretary.app.data.InsightSeverity
import com.personalsecretary.app.data.MonthlyCashFlow
import com.personalsecretary.app.data.SecretaryProfile
import com.personalsecretary.app.data.SsfLoanPayoffPlanner
import com.personalsecretary.app.data.SsfSummary
import com.personalsecretary.app.data.TransactionRecord
import com.personalsecretary.app.data.TransactionSplitItem
import com.personalsecretary.app.ui.screens.ClaraScreen
import com.personalsecretary.app.ui.screens.LedgerScreen
import com.personalsecretary.app.ui.screens.LedgerSection
import com.personalsecretary.app.ui.screens.PulseScreen
import com.personalsecretary.app.ui.screens.StudioScreen
import com.personalsecretary.app.ui.theme.ClaraAtelierTheme
import com.personalsecretary.app.ui.theme.LinenCanvas
import com.personalsecretary.app.update.OtaUpdateState
import java.time.LocalDate

private fun sampleProfile() = SecretaryProfile(
    userName = "Siroj",
    secretaryName = "Clara",
    currencySymbol = "Rs.",
    monthlySpendBudget = 35_000.0,
    advisorBrainMode = "AUTO",
    geminiModelName = "gemini-2.5-flash"
)

private fun sampleTransactions(): List<TransactionRecord> = listOf(
    TransactionRecord(
        id = "tx_1",
        accountType = AccountType.DEBIT,
        dateIso = "2026-12-20",
        rawDate = "2026-12-20",
        description = "Himalayan Java Coffee",
        normalizedDescription = "Himalayan Java Coffee",
        debit = 420.0,
        credit = 0.0,
        balance = 148_250.0,
        category = "Food & Dining"
    ),
    TransactionRecord(
        id = "tx_2",
        accountType = AccountType.DEBIT,
        dateIso = "2026-12-20",
        rawDate = "2026-12-20",
        description = "Bhatbhateni Mart",
        normalizedDescription = "Bhatbhateni Mart",
        debit = 2_350.0,
        credit = 0.0,
        balance = 148_670.0,
        category = "Groceries",
        splits = listOf(
            TransactionSplitItem("Fresh Produce", "Groceries", 1_650.0),
            TransactionSplitItem("Household Supplies", "Household", 700.0)
        )
    ),
    TransactionRecord(
        id = "tx_3",
        accountType = AccountType.DEBIT,
        dateIso = "2026-12-19",
        rawDate = "2026-12-19",
        description = "Monthly Salary Credit",
        normalizedDescription = "Monthly Salary Credit",
        debit = 0.0,
        credit = 115_000.0,
        balance = 151_020.0,
        category = "Salary & Income"
    ),
    TransactionRecord(
        id = "tx_4",
        accountType = AccountType.DEBIT,
        dateIso = "2026-12-18",
        rawDate = "2026-12-18",
        description = "Pathao Ride",
        normalizedDescription = "Pathao Ride",
        debit = 310.0,
        credit = 0.0,
        balance = 36_020.0,
        category = "Transport"
    )
)

private fun sampleSnapshot(): ExecutiveSnapshot {
    val ssf = SsfSummary(
        refundableAmount = 540_000.0,
        contributedMonths = 64,
        pensionAmount = 162_000.0,
        retirementAmount = 320_000.0,
        interestAmount = 58_000.0,
        accruedInterest = 6_200.0,
        loanAppliedPeriod = 2,
        duePrincipal = 210_000.0,
        accountInterest = 3_150.0,
        totalDueAmount = 213_150.0,
        netEquity = 326_850.0,
        netEquityWithAccrued = 333_050.0,
        interestSpread = 3_050.0
    )
    val txns = sampleTransactions()
    val plan = SsfLoanPayoffPlanner.buildPlan(
        ssf = ssf,
        profile = sampleProfile(),
        investableSurplus = 54_000.0,
        monthlyNetSurplusEstimate = 42_000.0,
        tobaccoAlcohol30d = 0.0,
        today = LocalDate.of(2026, 12, 20)
    )
    val forecast = CashFlowForecastEngine.computeForecast(
        transactions = txns,
        ssf = ssf,
        profile = sampleProfile(),
        today = LocalDate.of(2026, 12, 20)
    )
    return ExecutiveSnapshot(
        debitBalance = 148_250.0,
        creditCardBalance = -12_400.0,
        ssfSummary = ssf,
        ssfPayoffPlan = plan,
        earningsTotal = 28_500.0,
        earningsMonthLabel = "December 2026",
        netWorthEstimate = 462_700.0,
        investableSurplus = 54_000.0,
        currentMonthKey = "2026-12",
        currentMonthIncome = 115_000.0,
        currentMonthExpense = 19_850.0,
        budgetUsedPercent = 56.7,
        dailyBurnRate30d = 992.0,
        dailyBudgetAllowance = 1_167.0,
        todaySpend = 420.0,
        yesterdaySpend = 1_480.0,
        avgDailySpend7d = 965.0,
        dailyExpenses14d = listOf(
            DailyExpenseSummary(
                dateIso = "2026-12-14",
                dayShortLabel = "Mon",
                totalSpend = 640.0,
                totalIncome = 0.0,
                txCount = 2,
                topCategory = "Food & Dining",
                status = DailySpendStatus.UNDER_BUDGET,
                advice = "Calm start to the week."
            ),
            DailyExpenseSummary(
                dateIso = "2026-12-15",
                dayShortLabel = "Tue",
                totalSpend = 1_050.0,
                totalIncome = 0.0,
                txCount = 3,
                topCategory = "Groceries",
                status = DailySpendStatus.WATCH,
                advice = "Right near daily allowance."
            ),
            DailyExpenseSummary(
                dateIso = "2026-12-16",
                dayShortLabel = "Wed",
                totalSpend = 0.0,
                totalIncome = 0.0,
                txCount = 0,
                topCategory = "None",
                status = DailySpendStatus.NO_SPEND,
                advice = "Zero-spend day."
            ),
            DailyExpenseSummary(
                dateIso = "2026-12-17",
                dayShortLabel = "Thu",
                totalSpend = 820.0,
                totalIncome = 0.0,
                txCount = 2,
                topCategory = "Transport",
                status = DailySpendStatus.UNDER_BUDGET,
                advice = "Well within pace."
            ),
            DailyExpenseSummary(
                dateIso = "2026-12-18",
                dayShortLabel = "Fri",
                totalSpend = 1_920.0,
                totalIncome = 0.0,
                txCount = 4,
                topCategory = "Food & Dining",
                status = DailySpendStatus.OVER_BUDGET,
                advice = "Dining spike pushed over cap."
            ),
            DailyExpenseSummary(
                dateIso = "2026-12-19",
                dayShortLabel = "Yest",
                totalSpend = 1_480.0,
                totalIncome = 115_000.0,
                txCount = 2,
                topCategory = "Groceries",
                status = DailySpendStatus.OVER_BUDGET,
                advice = "Grocery restock day."
            ),
            DailyExpenseSummary(
                dateIso = "2026-12-20",
                dayShortLabel = "Today",
                totalSpend = 420.0,
                totalIncome = 0.0,
                txCount = 2,
                topCategory = "Food & Dining",
                status = DailySpendStatus.UNDER_BUDGET,
                advice = "Rs. 747 safe to spend remaining today.",
                transactions = txns.take(2)
            )
        ),
        dailyCoachingHeadline = "7-day pace is Rs. 202/day under your allowance.",
        dailyCoachingSuggestions = listOf(
            "Keeping dining under Rs. 600/day preserves Rs. 15,000+ monthly surplus.",
            "Consider routing Rs. 18,000/mo toward your SSF Special Loan."
        ),
        monthlyCashFlows = listOf(
            MonthlyCashFlow("2026-08", 112_000.0, 34_200.0),
            MonthlyCashFlow("2026-09", 118_000.0, 29_800.0),
            MonthlyCashFlow("2026-10", 115_000.0, 38_400.0),
            MonthlyCashFlow("2026-11", 121_000.0, 31_100.0),
            MonthlyCashFlow("2026-12", 115_000.0, 19_850.0)
        ),
        topCategories30d = listOf(
            CategorySpend("Groceries", 8_400.0, 9, 42.0),
            CategorySpend("Food & Dining", 5_950.0, 11, 30.0),
            CategorySpend("Transport", 3_100.0, 7, 16.0),
            CategorySpend("Utilities", 2_400.0, 2, 12.0)
        ),
        allTimeCategories = listOf(
            CategorySpend("Groceries", 68_400.0, 62, 39.0),
            CategorySpend("Food & Dining", 49_200.0, 84, 28.0)
        ),
        hygieneReport = FinancialHygieneReport(
            rawDebitRows = 312,
            uniqueDebitRows = 310,
            duplicatesRemoved = 2,
            lastSyncedLabel = "Synced 4m ago · 310 rows"
        ),
        insights = listOf(
            ExecutiveInsight(
                id = "pace_ok",
                domain = InsightDomain.FINANCIAL,
                severity = InsightSeverity.POSITIVE,
                title = "Monthly budget on calm trajectory",
                detail = "56.7% of Rs. 35,000 budget used with 11 days remaining.",
                recommendation = "Maintain Rs. 1,167/day cap to finish Rs. 2,800 under target."
            ),
            ExecutiveInsight(
                id = "ssf_plan",
                domain = InsightDomain.FINANCIAL,
                severity = InsightSeverity.INFO,
                title = "SSF Special Loan payoff opportunity",
                detail = "Daily loan interest burn is Rs. 27/day at 4.70% p.a.",
                recommendation = "A 12-month payoff schedule saves Rs. 9,400+ in future interest."
            )
        ),
        forecast = forecast
    )
}

private fun sampleForecastReport() = GeminiForecastReport(
    headline = "On pace to finish Rs. 4,250 under budget with Rs. 163,400 closing cash.",
    spendingDiagnosis = "Weekend spending runs 1.6x higher than weekdays; Groceries is tracking steady against your 3-month norm.",
    earningsDiagnosis = "Debit Card salary averages Rs. 115,000/mo with strong 92/100 stability and zero missed pay cycles.",
    outlook3To6Months = "At this pace your liquid balance projects to Rs. 365k in 3 months and Rs. 582k in 6 months (4.8 mo cash runway).",
    riskFlag = "Reserve Rs. 4,200 for recurring internet and utility bills expected before month-end.",
    recommendations = listOf(
        ForecastRecommendation(
            title = "Route surplus into SSF Special Loan",
            detail = "Redirecting Rs. 20,000/mo from projected surplus cuts loan duration below 12 months.",
            impactLabel = "Saves Rs. 9,400",
            priority = "POSITIVE",
            category = "SSF"
        ),
        ForecastRecommendation(
            title = "Cap weekend dining below Rs. 1,400",
            detail = "Keeping Friday–Saturday dining within cap protects your Rs. 35,000 monthly target.",
            impactLabel = "Saves Rs. 3,200/mo",
            priority = "HIGH",
            category = "Food & Dining"
        )
    ),
    modelDisplayName = "Gemini 2.5 Flash",
    isAiGenerated = true
)

@Preview(showBackground = true, widthDp = 412, heightDp = 915, name = "Pulse Editorial Home")
@Composable
fun PulseScreenPreview() {
    ClaraAtelierTheme {
        Box(modifier = Modifier.fillMaxSize().background(LinenCanvas)) {
            PulseScreen(
                snapshot = sampleSnapshot(),
                profile = sampleProfile(),
                briefingText = "### Morning Position\n- Liquid balance stands at **Rs. 148,250** with **Rs. 747** safe to spend today.\n- 7-day daily burn averages **Rs. 965/d**, comfortably below your Rs. 1,167 cap.\n- SSF net equity reached **Rs. 326,850**.",
                isGeneratingBriefing = false,
                forecastReport = sampleForecastReport(),
                hasGeminiKey = true,
                isSyncingAll = false,
                availableOtaVersion = null,
                onOpenOtaSetup = {},
                onGenerateBriefing = {},
                onRefreshAll = {},
                onOpenClara = {},
                onOpenLedgerOverview = {},
                onOpenLedgerForecast = {},
                onOpenLedgerSsf = {}
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 915, name = "Ledger Forecast & Earnings")
@Composable
fun LedgerForecastPreview() {
    ClaraAtelierTheme {
        Box(modifier = Modifier.fillMaxSize().background(LinenCanvas)) {
            LedgerScreen(
                snapshot = sampleSnapshot(),
                profile = sampleProfile(),
                transactions = sampleTransactions(),
                forecastReport = sampleForecastReport(),
                hasGeminiKey = true,
                isSyncing = false,
                syncMessage = null,
                statusToast = null,
                requestedSection = LedgerSection.FORECAST,
                onSyncNow = {},
                onOpenQuickLog = {},
                onUpdateTransaction = { _, _, _, _ -> },
                onUpdateSsfPlan = { _, _, _, _ -> },
                onAskClaraAboutDailyExpenses = {},
                onAskClaraAboutSsfLoan = {},
                onNavigateToStudio = {}
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 915, name = "Ledger Overview")
@Composable
fun LedgerOverviewPreview() {
    ClaraAtelierTheme {
        Box(modifier = Modifier.fillMaxSize().background(LinenCanvas)) {
            LedgerScreen(
                snapshot = sampleSnapshot(),
                profile = sampleProfile(),
                transactions = sampleTransactions(),
                isSyncing = false,
                syncMessage = null,
                statusToast = null,
                requestedSection = LedgerSection.OVERVIEW,
                onSyncNow = {},
                onOpenQuickLog = {},
                onUpdateTransaction = { _, _, _, _ -> },
                onUpdateSsfPlan = { _, _, _, _ -> },
                onAskClaraAboutDailyExpenses = {},
                onAskClaraAboutSsfLoan = {},
                onNavigateToStudio = {}
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 915, name = "Ledger Transactions")
@Composable
fun LedgerTransactionsPreview() {
    ClaraAtelierTheme {
        Box(modifier = Modifier.fillMaxSize().background(LinenCanvas)) {
            LedgerScreen(
                snapshot = sampleSnapshot(),
                profile = sampleProfile(),
                transactions = sampleTransactions(),
                isSyncing = false,
                syncMessage = null,
                statusToast = null,
                requestedSection = LedgerSection.TRANSACTIONS,
                onSyncNow = {},
                onOpenQuickLog = {},
                onUpdateTransaction = { _, _, _, _ -> },
                onUpdateSsfPlan = { _, _, _, _ -> },
                onAskClaraAboutDailyExpenses = {},
                onAskClaraAboutSsfLoan = {},
                onNavigateToStudio = {}
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 915, name = "Ledger SSF Plan")
@Composable
fun LedgerSsfPreview() {
    ClaraAtelierTheme {
        Box(modifier = Modifier.fillMaxSize().background(LinenCanvas)) {
            LedgerScreen(
                snapshot = sampleSnapshot(),
                profile = sampleProfile(),
                transactions = sampleTransactions(),
                isSyncing = false,
                syncMessage = null,
                statusToast = null,
                requestedSection = LedgerSection.SSF,
                onSyncNow = {},
                onOpenQuickLog = {},
                onUpdateTransaction = { _, _, _, _ -> },
                onUpdateSsfPlan = { _, _, _, _ -> },
                onAskClaraAboutDailyExpenses = {},
                onAskClaraAboutSsfLoan = {},
                onNavigateToStudio = {}
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 915, name = "Clara Welcome")
@Composable
fun ClaraWelcomePreview() {
    ClaraAtelierTheme {
        Box(modifier = Modifier.fillMaxSize().background(LinenCanvas)) {
            ClaraScreen(
                profile = sampleProfile(),
                messages = emptyList(),
                pendingActions = emptyList(),
                executingActionIds = emptySet(),
                streamingReply = "",
                isGenerating = false,
                engineStatusLabel = "Gemini 2.5 Flash · Ready",
                isAiReady = true,
                onSendMessage = {},
                onStopGeneration = {},
                onClearChat = {},
                onApproveAction = {},
                onDismissAction = {},
                onOpenStudio = {}
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 915, name = "Clara Chat")
@Composable
fun ClaraChatPreview() {
    ClaraAtelierTheme {
        Box(modifier = Modifier.fillMaxSize().background(LinenCanvas)) {
            ClaraScreen(
                profile = sampleProfile(),
                messages = listOf(
                    ChatMessage("msg_1", ChatRole.USER, "How is my spending pace this month?", 1L),
                    ChatMessage(
                        id = "msg_2",
                        role = ChatRole.ASSISTANT,
                        content = "### December Budget Pace\n- You have spent **Rs. 19,850** (56.7% of Rs. 35,000).\n- Your 7-day average is **Rs. 965/day** vs your **Rs. 1,167/day** allowance.\n- Top category: **Groceries** at Rs. 8,400.",
                        timestampMillis = 2L,
                        engineTag = "Gemini 2.5 Flash",
                        tokensPerSec = 48.2f
                    )
                ),
                pendingActions = emptyList(),
                executingActionIds = emptySet(),
                streamingReply = "",
                isGenerating = false,
                engineStatusLabel = "Gemini 2.5 Flash · Ready",
                isAiReady = true,
                onSendMessage = {},
                onStopGeneration = {},
                onClearChat = {},
                onApproveAction = {},
                onDismissAction = {},
                onOpenStudio = {}
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 915, name = "Studio Preferences")
@Composable
fun StudioScreenPreview() {
    ClaraAtelierTheme {
        Box(modifier = Modifier.fillMaxSize().background(LinenCanvas)) {
            StudioScreen(
                profile = sampleProfile(),
                detectedModelFiles = emptyList(),
                engineStatusLabel = "Gemini 2.5 Flash · Ready",
                isModelLoading = false,
                isGemmaLoaded = false,
                modelImportProgress = null,
                otaState = OtaUpdateState(),
                statusToast = null,
                onSaveProfile = {},
                onSyncDayBook = {},
                onImportCsvPicker = {},
                onPickLiteRtModel = {},
                onScanModels = {},
                onSelectModelPath = {},
                onLoadGemma = {},
                onUnloadGemma = {},
                onCheckForUpdate = {},
                onDownloadAndInstallUpdate = {}
            )
        }
    }
}
