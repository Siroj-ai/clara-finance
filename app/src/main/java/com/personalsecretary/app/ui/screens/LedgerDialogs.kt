package com.personalsecretary.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.personalsecretary.app.data.AccountType
import com.personalsecretary.app.data.ClientDealRecord
import com.personalsecretary.app.data.DayBookParserAndHygiene
import com.personalsecretary.app.data.ExecutiveAnalyticsEngine
import com.personalsecretary.app.data.IpoHoldRecord
import com.personalsecretary.app.data.SsfLoanPayoffPlanner
import com.personalsecretary.app.data.TransactionRecord
import com.personalsecretary.app.data.TransactionSplitItem
import com.personalsecretary.app.data.displayLabel
import com.personalsecretary.app.ui.components.AtelierFilterChip
import com.personalsecretary.app.ui.components.atelierTextFieldColors
import com.personalsecretary.app.ui.theme.CobaltInk
import com.personalsecretary.app.ui.theme.CobaltPrimary
import com.personalsecretary.app.ui.theme.CobaltSoft
import com.personalsecretary.app.ui.theme.HairlineRule
import com.personalsecretary.app.ui.theme.InkMuted
import com.personalsecretary.app.ui.theme.InkPrimary
import com.personalsecretary.app.ui.theme.InkSecondary
import com.personalsecretary.app.ui.theme.IrisAccent
import com.personalsecretary.app.ui.theme.IrisSoft
import com.personalsecretary.app.ui.theme.OchreSoft
import com.personalsecretary.app.ui.theme.OchreWarning
import com.personalsecretary.app.ui.theme.OlivePositive
import com.personalsecretary.app.ui.theme.OliveSoft
import com.personalsecretary.app.ui.theme.PaperOnInk
import com.personalsecretary.app.ui.theme.PaperSurface
import com.personalsecretary.app.ui.theme.StoneSurface
import com.personalsecretary.app.ui.theme.TerracottaAlert
import java.util.Locale
import kotlin.math.abs

@Composable
fun AddTransactionDialog(
    currency: String,
    hasAppsScript: Boolean,
    availableCategories: List<String>,
    onDismiss: () -> Unit,
    onSubmit: (
        description: String,
        amount: Double,
        isDebit: Boolean,
        category: String,
        pushRemote: Boolean,
        splits: List<TransactionSplitItem>,
        accountType: AccountType,
        fundingSource: String
    ) -> Unit
) {
    var accountType by remember { mutableStateOf(AccountType.DEBIT) }
    var fundingSource by remember { mutableStateOf("Other Bank") }
    var desc by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var isDebit by remember { mutableStateOf(true) }
    var category by remember { mutableStateOf("Food & Dining") }
    var splitMode by remember { mutableStateOf(false) }
    var splits by remember { mutableStateOf<List<TransactionSplitItem>>(emptyList()) }
    var pushRemote by remember { mutableStateOf(hasAppsScript) }

    val quickCategories = remember(availableCategories) {
        availableCategories.ifEmpty { DayBookParserAndHygiene.SHEET_CATEGORIES }
    }
    val otherBankPresets = remember {
        listOf("Other Bank", "eSewa", "Khalti", "ConnectIPS", "Nabil", "NIC Asia")
    }
    val shopCreditPresets = remember {
        listOf("Kirana", "Mart", "Pharmacy", "Dairy", "Tea Shop")
    }
    val wifeCashPresets = remember {
        listOf(
            Triple("Commute", "Bus / Commute", "Transportation"),
            Triple("Cigarette", "Cigarette", "Cigarette"),
            Triple("Tea & Snacks", "Chiya & Snacks", "Food & Dining"),
            Triple("Food", "Lunch / Khaja", "Food & Dining")
        )
    }
    val isWifeCash = accountType == AccountType.WIFE_CASH
    val isOtherBank = accountType == AccountType.OTHER_BANK
    val isCashWallet = accountType == AccountType.CASH_WALLET
    val isShopCredit = accountType == AccountType.SHOP_CREDIT
    val isSyncedBank = accountType == AccountType.DEBIT ||
        accountType == AccountType.SIDDHARTHA ||
        accountType == AccountType.MYRA_NABIL
    val effectiveIsDebit = if (isWifeCash || isShopCredit) true else isDebit
    val parsedTotal = amountText.trim().replace(",", "").toDoubleOrNull() ?: 0.0
    val allocated = splits.sumOf { it.amount }
    val overAllocated = effectiveIsDebit && splitMode && parsedTotal > 0.0 && allocated > parsedTotal + 0.01
    val tfColors = atelierTextFieldColors()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PaperSurface,
        shape = RoundedCornerShape(18.dp),
        title = {
            Text(
                text = "Log Transaction",
                style = MaterialTheme.typography.titleLarge,
                color = InkPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "PAID VIA",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val row1 = listOf(
                        Triple(AccountType.DEBIT, "Nabil", InkPrimary),
                        Triple(AccountType.SIDDHARTHA, "Siddhartha", CobaltPrimary),
                        Triple(AccountType.MYRA_NABIL, "Myra Nabil", IrisAccent)
                    )
                    val row2 = listOf(
                        Triple(AccountType.CASH_WALLET, "Cash Wallet", OlivePositive),
                        Triple(AccountType.SHOP_CREDIT, "Shop Credit", OchreWarning)
                    )
                    val row3 = listOf(
                        Triple(AccountType.OTHER_BANK, "Other Bank", CobaltPrimary),
                        Triple(AccountType.WIFE_CASH, "Wife Cash", IrisAccent)
                    )
                    listOf(row1, row2, row3).forEach { sourceRow ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            sourceRow.forEach { (type, label, activeColor) ->
                                val selected = accountType == type
                                Surface(
                                    shape = RoundedCornerShape(9.dp),
                                    color = if (selected) activeColor else PaperSurface,
                                    border = BorderStroke(1.dp, if (selected) activeColor else HairlineRule),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(9.dp))
                                        .clickable {
                                            accountType = type
                                            when (type) {
                                                AccountType.OTHER_BANK -> {
                                                    pushRemote = false
                                                    if (fundingSource.isBlank() || fundingSource in shopCreditPresets) {
                                                        fundingSource = "Other Bank"
                                                    }
                                                }
                                                AccountType.CASH_WALLET -> {
                                                    pushRemote = false
                                                }
                                                AccountType.SHOP_CREDIT -> {
                                                    isDebit = true
                                                    pushRemote = false
                                                    if (fundingSource.isBlank() || fundingSource in otherBankPresets) {
                                                        fundingSource = "Kirana"
                                                    }
                                                    if (category == "Salary & Income" || category == "Self Transfer") {
                                                        category = "Groceries"
                                                    }
                                                }
                                                AccountType.WIFE_CASH -> {
                                                    isDebit = true
                                                    splitMode = false
                                                    pushRemote = false
                                                    if (desc.isBlank()) {
                                                        desc = "Bus / Commute"
                                                        category = "Transportation"
                                                    }
                                                }
                                                else -> Unit
                                            }
                                        }
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (selected) PaperSurface else InkSecondary,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 6.dp, vertical = 9.dp),
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }

                if (isWifeCash) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = IrisSoft,
                        border = BorderStroke(1.dp, IrisAccent.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Non-repayable household cash — counts in habits, categories & Gemini advice without touching your Debit Card balance.",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkPrimary,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        wifeCashPresets.forEach { (chipLabel, presetDesc, presetCat) ->
                            AtelierFilterChip(
                                selected = desc.equals(presetDesc, ignoreCase = true),
                                label = chipLabel,
                                selectedContainerColor = IrisAccent,
                                selectedLabelColor = PaperSurface,
                                onClick = {
                                    desc = presetDesc
                                    category = presetCat
                                }
                            )
                        }
                    }
                } else if (isCashWallet) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = OliveSoft,
                        border = BorderStroke(1.dp, OlivePositive.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Cash in pocket (from ATM withdrawals) — logs on the exact date spent and updates your remaining Cash Wallet balance without double-counting.",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkPrimary,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                } else if (isShopCredit) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = OchreSoft,
                        border = BorderStroke(1.dp, OchreWarning.copy(alpha = 0.30f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Unpaid shop khata / udharo — tracks what you owe & deducts from Safe-to-Spend immediately. Settle in 1 tap when you pay from your bank!",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkPrimary,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        shopCreditPresets.forEach { shop ->
                            AtelierFilterChip(
                                selected = fundingSource.equals(shop, ignoreCase = true),
                                label = shop,
                                selectedContainerColor = OchreWarning,
                                selectedLabelColor = PaperSurface,
                                onClick = { fundingSource = shop }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = fundingSource,
                        onValueChange = { fundingSource = it },
                        label = { Text("Shop Name (e.g. Kirana, Mart)") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else if (isOtherBank) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = CobaltSoft,
                        border = BorderStroke(1.dp, CobaltPrimary.copy(alpha = 0.22f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Tracked locally separately from your primary Debit Card sheet. Use 'Self Transfer' for wallet loads so spending isn't double-counted.",
                            style = MaterialTheme.typography.bodySmall,
                            color = CobaltInk,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        otherBankPresets.forEach { bank ->
                            AtelierFilterChip(
                                selected = fundingSource.equals(bank, ignoreCase = true),
                                label = bank,
                                selectedContainerColor = CobaltPrimary,
                                selectedLabelColor = PaperSurface,
                                onClick = { fundingSource = bank }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = fundingSource,
                        onValueChange = { fundingSource = it },
                        label = { Text("Bank or Wallet Name") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (!isWifeCash && !isShopCredit) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = if (isDebit) TerracottaAlert else PaperSurface,
                            border = BorderStroke(1.dp, if (isDebit) TerracottaAlert else HairlineRule),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .clickable {
                                    isDebit = true
                                    if (category == "Salary & Income" || category == "Self Transfer") category = "Food & Dining"
                                }
                        ) {
                            Text(
                                text = if (isCashWallet) "Cash Out" else "Expense (Debit)",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isDebit) PaperSurface else InkSecondary,
                                fontWeight = if (isDebit) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 10.dp)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = if (!isDebit) OlivePositive else PaperSurface,
                            border = BorderStroke(1.dp, if (!isDebit) OlivePositive else HairlineRule),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .clickable {
                                    isDebit = false
                                    splitMode = false
                                    category = if (isOtherBank || isCashWallet) "Self Transfer" else "Salary & Income"
                                }
                        ) {
                            Text(
                                text = if (isCashWallet) "Cash Top-Up" else "Income (Credit)",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (!isDebit) PaperSurface else InkSecondary,
                                fontWeight = if (!isDebit) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = {
                        Text(
                            when {
                                isWifeCash -> "Item (e.g. Bus / Commute, Cigarette)"
                                isCashWallet -> if (isDebit) "Cash Spend (e.g. Vegetables, Bus)" else "Cash Load (e.g. ATM Withdrawal)"
                                isShopCredit -> "Credit Item (e.g. Milk & Eggs, Snacks)"
                                isOtherBank -> "Description (e.g. eSewa QR Lunch)"
                                else -> "Description (e.g. Mart Bulk Purchase)"
                            }
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = tfColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("Total Amount ($currency)") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = tfColors,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                if (effectiveIsDebit && !isWifeCash) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AtelierFilterChip(
                            selected = !splitMode,
                            label = "Single",
                            onClick = { splitMode = false }
                        )
                        AtelierFilterChip(
                            selected = splitMode,
                            label = if (splits.isNotEmpty()) "Bulk Split (${splits.size})" else "Bulk Split",
                            onClick = { splitMode = true }
                        )
                    }
                }
                if (!splitMode || !effectiveIsDebit) {
                    OutlinedTextField(
                        value = category,
                        onValueChange = { category = it },
                        label = { Text("Category") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        quickCategories.forEach { cat ->
                            AtelierFilterChip(
                                selected = category.equals(cat, ignoreCase = true),
                                label = cat,
                                selectedContainerColor = CobaltPrimary,
                                selectedLabelColor = PaperSurface,
                                onClick = { category = cat }
                            )
                        }
                    }
                } else {
                    BulkSplitBreakdownEditor(
                        totalAmount = parsedTotal,
                        currency = currency,
                        fallbackCategory = category.ifBlank { "Groceries" },
                        categories = quickCategories,
                        splits = splits,
                        onSplitsChange = { updated ->
                            splits = updated
                            val dominant = updated
                                .groupBy { it.category }
                                .maxByOrNull { (_, items) -> items.sumOf { it.amount } }
                                ?.key
                            if (dominant != null) category = dominant
                        }
                    )
                }
                if (hasAppsScript && isSyncedBank) {
                    AtelierFilterChip(
                        selected = pushRemote,
                        label = if (pushRemote) "Sync to ${accountType.displayLabel()} Sheet: ON" else "Save locally only",
                        selectedContainerColor = OlivePositive,
                        selectedLabelColor = PaperSurface,
                        onClick = { pushRemote = !pushRemote }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !overAllocated,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = when (accountType) {
                        AccountType.WIFE_CASH -> IrisAccent
                        AccountType.CASH_WALLET -> OlivePositive
                        AccountType.SHOP_CREDIT -> OchreWarning
                        else -> InkPrimary
                    },
                    contentColor = PaperOnInk
                ),
                onClick = {
                    val amt = parsedTotal
                    if (amt > 0.0 && desc.isNotBlank()) {
                        val effectiveSplits = if (effectiveIsDebit && splitMode) splits.filter { it.amount > 0.0 } else emptyList()
                        val dominantCat = effectiveSplits
                            .groupBy { it.category }
                            .maxByOrNull { (_, items) -> items.sumOf { it.amount } }
                            ?.key
                        onSubmit(
                            desc.trim(),
                            amt,
                            effectiveIsDebit,
                            category.trim().ifBlank { dominantCat ?: "Other" },
                            if (isSyncedBank) pushRemote else false,
                            effectiveSplits,
                            accountType,
                            when (accountType) {
                                AccountType.WIFE_CASH -> "Cash (Wife)"
                                AccountType.CASH_WALLET -> "Cash Wallet"
                                AccountType.SHOP_CREDIT -> fundingSource.trim().ifBlank { "Shop Credit" }
                                AccountType.OTHER_BANK -> fundingSource.trim().ifBlank { "Other Bank" }
                                else -> ""
                            }
                        )
                    }
                }
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = InkSecondary) }
        }
    )
}

@Composable
fun ClarifyTransactionDialog(
    tx: TransactionRecord,
    currency: String,
    hasAppsScript: Boolean,
    availableCategories: List<String>,
    unpaidShopCreditByShop: Map<String, Double> = emptyMap(),
    activeIpoHolds: List<IpoHoldRecord> = emptyList(),
    clientDeals: List<ClientDealRecord> = emptyList(),
    onMoveAtmToCashWallet: (() -> Unit)? = null,
    onSettleShopCredit: ((shopName: String?) -> Unit)? = null,
    onTrackIpoHold: ((company: String, holdAmount: Double) -> Unit)? = null,
    onResolveIpoHold: ((holdId: String, allotted: Boolean) -> Unit)? = null,
    onCreateClientDeal: ((clientName: String, partyName: String, expectedPartyPayable: Double, expectedOfficeShare: Double) -> Unit)? = null,
    onLinkToClientDeal: ((dealId: String, role: String) -> Unit)? = null,
    onDismiss: () -> Unit,
    onSave: (description: String, category: String, splits: List<TransactionSplitItem>) -> Unit
) {
    var desc by remember(tx.id) { mutableStateOf(tx.normalizedDescription.ifBlank { tx.description }) }
    var category by remember(tx.id) { mutableStateOf(tx.category) }
    var splitMode by remember(tx.id) { mutableStateOf(tx.hasSplits) }
    var splits by remember(tx.id) { mutableStateOf(tx.splits) }
    val isSyncedBank = tx.accountType == AccountType.DEBIT ||
        tx.accountType == AccountType.SIDDHARTHA ||
        tx.accountType == AccountType.MYRA_NABIL
    var showClientDealForm by remember(tx.id) { mutableStateOf(false) }
    var dealClientName by remember(tx.id) { mutableStateOf(tx.normalizedDescription.ifBlank { tx.description }) }
    var dealPartyName by remember(tx.id) { mutableStateOf("Namaste Travel Pvt Ltd") }
    var dealPartyPayableText by remember(tx.id) { mutableStateOf("") }
    var dealOfficeShareText by remember(tx.id) { mutableStateOf("") }
    var ipoHoldAmtText by remember(tx.id) {
        val inferredHold = if (tx.balanceDiff <= -500.0) (-tx.balanceDiff).toInt().toString() else "1000"
        mutableStateOf(inferredHold)
    }
    val categories = remember(availableCategories) {
        availableCategories.ifEmpty { DayBookParserAndHygiene.SHEET_CATEGORIES }
    }
    val isDebit = tx.debit > 0.0
    val totalAmount = if (isDebit) tx.debit else tx.credit
    val amtLabel = if (isDebit) {
        "-${ExecutiveAnalyticsEngine.formatMoney(currency, tx.debit)}"
    } else {
        "+${ExecutiveAnalyticsEngine.formatMoney(currency, tx.credit)}"
    }
    val allocated = splits.sumOf { it.amount }
    val overAllocated = splitMode && isDebit && allocated > totalAmount + 0.01
    val tfColors = atelierTextFieldColors()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PaperSurface,
        shape = RoundedCornerShape(18.dp),
        title = {
            Text(
                text = "Clarify Transaction",
                style = MaterialTheme.typography.titleLarge,
                color = InkPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "${tx.dateIso}  ·  ${tx.accountType.displayLabel(tx.fundingSource)}  ·  $amtLabel",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isDebit) TerracottaAlert else OlivePositive
                )

                // 1-Tap ATM Withdrawal -> Cash Wallet action on synced bank outflows
                if (isSyncedBank && isDebit && onMoveAtmToCashWallet != null) {
                    val alreadyMoved = tx.settledByTxId == DayBookParserAndHygiene.FLAG_MOVED_TO_CASH_WALLET
                    val isAtm = DayBookParserAndHygiene.isAtmWithdrawal(tx)
                    if (alreadyMoved) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = OliveSoft,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Moved to Cash Wallet (marked Self Transfer — zero double-counting).",
                                style = MaterialTheme.typography.bodySmall,
                                color = OlivePositive,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    } else if (isAtm || tx.category.equals("Financial & Investments", ignoreCase = true) || tx.category.equals("Other", ignoreCase = true)) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = OliveSoft,
                            border = BorderStroke(1.dp, OlivePositive.copy(alpha = 0.30f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (isAtm) "ATM CASH WITHDRAWAL" else "CASH WITHDRAWAL?",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = OlivePositive,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Move ${ExecutiveAnalyticsEngine.formatWholeMoney(currency, tx.debit)} to Cash Wallet so daily cash spends track on exact dates without double-counting.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkPrimary
                                )
                                Button(
                                    onClick = onMoveAtmToCashWallet,
                                    shape = RoundedCornerShape(9.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = OlivePositive,
                                        contentColor = PaperSurface
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Move ${ExecutiveAnalyticsEngine.formatWholeMoney(currency, tx.debit)} to Cash Wallet", maxLines = 1)
                                }
                            }
                        }
                    }
                }

                // 1-Tap Shop Credit (Khata) settlement on synced bank outflows
                if (isSyncedBank && isDebit && onSettleShopCredit != null && unpaidShopCreditByShop.isNotEmpty() && tx.settledByTxId != DayBookParserAndHygiene.FLAG_SETTLED_SHOP_CREDIT) {
                    val totalOpen = DayBookParserAndHygiene.round2(unpaidShopCreditByShop.values.sum())
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = OchreSoft,
                        border = BorderStroke(1.dp, OchreWarning.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "SETTLE SHOP CREDIT (KHATA)",
                                style = MaterialTheme.typography.labelSmall,
                                color = OchreWarning,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Is this payment clearing an unpaid shop khata? Marks open items settled & tags this bank debit Self Transfer.",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkPrimary
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                unpaidShopCreditByShop.forEach { (shop, due) ->
                                    AtelierFilterChip(
                                        selected = true,
                                        label = "Settle $shop · ${ExecutiveAnalyticsEngine.formatWholeMoney(currency, due)}",
                                        selectedContainerColor = OchreWarning,
                                        selectedLabelColor = PaperSurface,
                                        onClick = { onSettleShopCredit(shop) }
                                    )
                                }
                                if (unpaidShopCreditByShop.size > 1) {
                                    AtelierFilterChip(
                                        selected = true,
                                        label = "Settle All · ${ExecutiveAnalyticsEngine.formatWholeMoney(currency, totalOpen)}",
                                        selectedContainerColor = InkPrimary,
                                        selectedLabelColor = PaperOnInk,
                                        onClick = { onSettleShopCredit(null) }
                                    )
                                }
                            }
                        }
                    }
                }

                // 1-Tap IPO / C-ASBA Hold Card on C-ASBA fee rows
                if (isSyncedBank && DayBookParserAndHygiene.isIpoCasbaFee(tx)) {
                    val matchingHold = activeIpoHolds.firstOrNull {
                        it.sourceTxFingerprint == tx.fingerprintKey() ||
                            (it.appliedDateIso == tx.dateIso && it.accountType == tx.accountType)
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = CobaltSoft,
                        border = BorderStroke(1.dp, CobaltPrimary.copy(alpha = 0.30f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "IPO / C-ASBA HOLD TRACKER",
                                style = MaterialTheme.typography.labelSmall,
                                color = CobaltInk,
                                fontWeight = FontWeight.Bold
                            )
                            if (matchingHold != null && onResolveIpoHold != null) {
                                Text(
                                    text = "${matchingHold.companyName} · ${ExecutiveAnalyticsEngine.formatWholeMoney(currency, matchingHold.holdAmount)} blocked (kept in Net Worth, zero spend).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkPrimary
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = { onResolveIpoHold(matchingHold.id, true) },
                                        shape = RoundedCornerShape(8.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = OlivePositive, contentColor = PaperSurface),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Allotted", maxLines = 1) }
                                    OutlinedButton(
                                        onClick = { onResolveIpoHold(matchingHold.id, false) },
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Not Allotted", maxLines = 1, color = InkPrimary) }
                                }
                            } else if (onTrackIpoHold != null) {
                                Text(
                                    text = "Track blocked IPO amount so it stays in Net Worth without flagging a balance gap or inflating spending.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkPrimary
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = ipoHoldAmtText,
                                        onValueChange = { ipoHoldAmtText = it },
                                        label = { Text("Blocked ($currency)") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        colors = tfColors,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Button(
                                        onClick = {
                                            val amt = ipoHoldAmtText.trim().replace(",", "").toDoubleOrNull() ?: 1000.0
                                            if (amt > 0.0) {
                                                onTrackIpoHold(DayBookParserAndHygiene.extractIpoCompanyName(tx), amt)
                                            }
                                        },
                                        shape = RoundedCornerShape(9.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = CobaltPrimary, contentColor = PaperSurface)
                                    ) { Text("Track Hold", maxLines = 1) }
                                }
                            }
                        }
                    }
                }

                // 1-Tap Client Deal (Namaste Travel Pass-Through & Margin) Card
                if (isSyncedBank) {
                    if (tx.isClientPassThrough) {
                        val linked = clientDeals.firstOrNull { it.id == tx.dealId }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = IrisSoft,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Linked to Client Deal${linked?.let { " '${it.clientName}'" }.orEmpty()} (${tx.dealRole.ifBlank { "Pass-Through" }}) — excluded from personal spend/salary.",
                                style = MaterialTheme.typography.bodySmall,
                                color = IrisAccent,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    } else if (!isDebit && tx.credit > 0.0 && onCreateClientDeal != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = IrisSoft,
                            border = BorderStroke(1.dp, IrisAccent.copy(alpha = 0.28f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "CLIENT PASS-THROUGH DEAL?",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = IrisAccent,
                                        fontWeight = FontWeight.Bold
                                    )
                                    TextButton(
                                        onClick = { showClientDealForm = !showClientDealForm },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(if (showClientDealForm) "Hide" else "Tag Deal", color = IrisAccent)
                                    }
                                }
                                if (!showClientDealForm) {
                                    Text(
                                        text = "If a client paid you to remit to Namaste Travel Pvt Ltd, tag it so only your net profit counts as Side Income.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = InkPrimary
                                    )
                                } else {
                                    val partyAmt = dealPartyPayableText.trim().replace(",", "").toDoubleOrNull() ?: 0.0
                                    val officeAmt = dealOfficeShareText.trim().replace(",", "").toDoubleOrNull() ?: 0.0
                                    val estMargin = DayBookParserAndHygiene.round2(tx.credit - partyAmt - officeAmt)
                                    OutlinedTextField(
                                        value = dealClientName,
                                        onValueChange = { dealClientName = it },
                                        label = { Text("Client / Booking Name") },
                                        singleLine = true,
                                        colors = tfColors,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = dealPartyName,
                                        onValueChange = { dealPartyName = it },
                                        label = { Text("Party (e.g. Namaste Travel Pvt Ltd)") },
                                        singleLine = true,
                                        colors = tfColors,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedTextField(
                                            value = dealPartyPayableText,
                                            onValueChange = { dealPartyPayableText = it },
                                            label = { Text("Party Cost") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            colors = tfColors,
                                            modifier = Modifier.weight(1f)
                                        )
                                        OutlinedTextField(
                                            value = dealOfficeShareText,
                                            onValueChange = { dealOfficeShareText = it },
                                            label = { Text("Office Share") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            colors = tfColors,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Text(
                                        text = "Escrow Payable: ${ExecutiveAnalyticsEngine.formatWholeMoney(currency, partyAmt + officeAmt)} · Your Net Margin: ${ExecutiveAnalyticsEngine.formatWholeMoney(currency, estMargin)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (estMargin >= 0.0) OlivePositive else TerracottaAlert,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Button(
                                        onClick = {
                                            onCreateClientDeal(
                                                dealClientName.trim().ifBlank { "Client Deal" },
                                                dealPartyName.trim().ifBlank { "Namaste Travel Pvt Ltd" },
                                                partyAmt,
                                                officeAmt
                                            )
                                        },
                                        shape = RoundedCornerShape(9.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = IrisAccent, contentColor = PaperSurface),
                                        modifier = Modifier.fillMaxWidth()
                                    ) { Text("Save Client Deal & Reserve Escrow", maxLines = 1) }
                                }
                            }
                        }
                    } else if (isDebit && onLinkToClientDeal != null && clientDeals.any { it.isOpen }) {
                        val openDeals = clientDeals.filter { it.isOpen }
                        val looksLikeNamaste = DayBookParserAndHygiene.isNamasteOrPartyPayment(tx)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = IrisSoft,
                            border = BorderStroke(1.dp, IrisAccent.copy(alpha = if (looksLikeNamaste) 0.45f else 0.25f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (looksLikeNamaste) "NAMASTE TRAVEL / PARTY REMITTANCE" else "LINK TO OPEN CLIENT DEAL?",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = IrisAccent,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Link this bank debit as a pass-through remittance so it clears escrow without counting as personal spending.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkPrimary
                                )
                                openDeals.take(3).forEach { deal ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        AtelierFilterChip(
                                            selected = true,
                                            label = "Party: ${deal.clientName.take(16)}",
                                            selectedContainerColor = IrisAccent,
                                            selectedLabelColor = PaperSurface,
                                            onClick = { onLinkToClientDeal(deal.id, "PARTY_PAYMENT") }
                                        )
                                        AtelierFilterChip(
                                            selected = false,
                                            label = "Office Share",
                                            onClick = { onLinkToClientDeal(deal.id, "OFFICE_SHARE") }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = { Text("What was this for?") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = tfColors,
                    modifier = Modifier.fillMaxWidth()
                )
                if (isDebit) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AtelierFilterChip(
                            selected = !splitMode,
                            label = "Single",
                            onClick = { splitMode = false }
                        )
                        AtelierFilterChip(
                            selected = splitMode,
                            label = if (splits.isNotEmpty()) "Bulk Split (${splits.size})" else "Bulk Split",
                            onClick = { splitMode = true }
                        )
                    }
                }

                if (!splitMode || !isDebit) {
                    OutlinedTextField(
                        value = category,
                        onValueChange = { category = it },
                        label = { Text("Google Sheets Category") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        categories.forEach { cat ->
                            AtelierFilterChip(
                                selected = category.equals(cat, ignoreCase = true),
                                label = cat,
                                selectedContainerColor = CobaltPrimary,
                                selectedLabelColor = PaperSurface,
                                onClick = { category = cat }
                            )
                        }
                    }
                } else {
                    BulkSplitBreakdownEditor(
                        totalAmount = totalAmount,
                        currency = currency,
                        fallbackCategory = category.ifBlank { "Other" },
                        categories = categories,
                        splits = splits,
                        onSplitsChange = { updated ->
                            splits = updated
                            val dominant = updated
                                .groupBy { it.category }
                                .maxByOrNull { (_, items) -> items.sumOf { it.amount } }
                                ?.key
                            if (dominant != null && (category.isBlank() || category.equals("Uncategorized", ignoreCase = true) || category.equals("Other", ignoreCase = true))) {
                                category = dominant
                            }
                        }
                    )
                }

                val canSyncRemote = hasAppsScript && (tx.accountType == AccountType.DEBIT || tx.accountType == AccountType.CREDIT)
                if (canSyncRemote) {
                    Text(
                        text = if (splitMode && splits.isNotEmpty()) {
                            "Syncs split items directly to your 'Split Items' tab without altering bank balance."
                        } else {
                            "Syncs description & Category directly to Google Sheets."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = OlivePositive
                    )
                }
            }
        },
        confirmButton = {
            val canSyncRemote = hasAppsScript && (tx.accountType == AccountType.DEBIT || tx.accountType == AccountType.CREDIT)
            Button(
                enabled = !overAllocated,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = InkPrimary, contentColor = PaperOnInk),
                onClick = {
                    val effectiveSplits = if (splitMode && isDebit) splits.filter { it.amount > 0.0 } else emptyList()
                    val dominantCat = effectiveSplits
                        .groupBy { it.category }
                        .maxByOrNull { (_, items) -> items.sumOf { it.amount } }
                        ?.key
                    val finalCat = when {
                        effectiveSplits.isNotEmpty() &&
                            (category.isBlank() || category.equals("Uncategorized", ignoreCase = true)) -> dominantCat ?: "Other"
                        else -> category.trim().ifBlank { dominantCat ?: "Other" }
                    }
                    onSave(
                        desc.trim().ifBlank { tx.normalizedDescription },
                        finalCat,
                        effectiveSplits
                    )
                }
            ) { Text(if (canSyncRemote) "Save & Sync" else "Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = InkSecondary) }
        }
    )
}

@Composable
private fun BulkSplitBreakdownEditor(
    totalAmount: Double,
    currency: String,
    fallbackCategory: String,
    categories: List<String>,
    splits: List<TransactionSplitItem>,
    onSplitsChange: (List<TransactionSplitItem>) -> Unit
) {
    var itemLabel by remember { mutableStateOf("") }
    var itemAmountText by remember { mutableStateOf("") }
    var itemCategory by remember(categories) { mutableStateOf(categories.firstOrNull() ?: "Groceries") }

    val allocated = DayBookParserAndHygiene.round2(splits.sumOf { it.amount })
    val remaining = DayBookParserAndHygiene.round2(totalAmount - allocated)
    val isOver = totalAmount > 0.0 && allocated > totalAmount + 0.01
    val progress = if (totalAmount > 0.0) (allocated / totalAmount).toFloat().coerceIn(0f, 1f) else 0f
    val tfColors = atelierTextFieldColors()

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = StoneSurface.copy(alpha = 0.7f),
            border = BorderStroke(
                1.dp,
                when {
                    isOver -> TerracottaAlert.copy(alpha = 0.65f)
                    totalAmount > 0.0 && remaining <= 0.01 -> OlivePositive.copy(alpha = 0.55f)
                    else -> HairlineRule
                }
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Allocated: ${ExecutiveAnalyticsEngine.formatMoney(currency, allocated)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = InkPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = when {
                            totalAmount <= 0.0 -> "Enter total above"
                            isOver -> "Over by ${ExecutiveAnalyticsEngine.formatMoney(currency, -remaining)}"
                            remaining <= 0.01 -> "100% Allocated"
                            else -> "Left: ${ExecutiveAnalyticsEngine.formatMoney(currency, remaining)}"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = when {
                            isOver -> TerracottaAlert
                            totalAmount > 0.0 && remaining <= 0.01 -> OlivePositive
                            else -> OchreWarning
                        },
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (totalAmount > 0.0) {
                    LinearProgressIndicator(
                        progress = { progress },
                        color = if (isOver) TerracottaAlert else if (remaining <= 0.01) OlivePositive else CobaltPrimary,
                        trackColor = HairlineRule,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(CircleShape)
                    )
                }
                if (totalAmount > 0.0 && remaining >= 0.01 && splits.isNotEmpty()) {
                    Text(
                        text = "Unallocated remainder stays under '$fallbackCategory'.",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted
                    )
                }
            }
        }

        if (splits.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                splits.forEachIndexed { idx, part ->
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = PaperSurface,
                        border = BorderStroke(1.dp, HairlineRule),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                                Text(
                                    text = part.label.ifBlank { part.category },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = part.category,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CobaltInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = ExecutiveAnalyticsEngine.formatMoney(currency, part.amount),
                                style = MaterialTheme.typography.labelLarge,
                                color = InkPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(
                                onClick = {
                                    onSplitsChange(splits.filterIndexed { i, _ -> i != idx })
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Remove item",
                                    tint = TerracottaAlert,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        Text(
            text = "ADD SPLIT ITEM",
            style = MaterialTheme.typography.labelSmall,
            color = InkMuted
        )
        OutlinedTextField(
            value = itemLabel,
            onValueChange = { itemLabel = it },
            label = { Text("Item / Note (e.g. Rice, Coffee)") },
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            colors = tfColors,
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = itemAmountText,
                onValueChange = { itemAmountText = it },
                label = { Text("Amount ($currency)") },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                colors = tfColors,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f)
            )
            if (remaining >= 0.01) {
                OutlinedButton(
                    onClick = {
                        itemAmountText = if (abs(remaining - remaining.toLong().toDouble()) < 0.005) {
                            remaining.toLong().toString()
                        } else {
                            String.format(Locale.US, "%.2f", remaining)
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, HairlineRule),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Text("Fill Left", color = CobaltInk, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            categories.forEach { cat ->
                AtelierFilterChip(
                    selected = itemCategory.equals(cat, ignoreCase = true),
                    label = cat,
                    selectedContainerColor = CobaltPrimary,
                    selectedLabelColor = PaperSurface,
                    onClick = { itemCategory = cat }
                )
            }
        }
        OutlinedButton(
            onClick = {
                val amt = itemAmountText.trim().replace(",", "").toDoubleOrNull() ?: return@OutlinedButton
                if (amt > 0.0) {
                    val newItem = TransactionSplitItem(
                        label = itemLabel.trim().ifBlank { itemCategory },
                        category = itemCategory,
                        amount = DayBookParserAndHygiene.round2(amt)
                    )
                    onSplitsChange(splits + newItem)
                    itemLabel = ""
                    itemAmountText = ""
                }
            },
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, HairlineRule),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, tint = InkPrimary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Add Item to Breakdown", color = InkPrimary, maxLines = 1, softWrap = false)
        }
    }
}

@Composable
fun CustomSsfMonthsDialog(
    currentMonths: Int,
    onDismiss: () -> Unit,
    onSave: (months: Int) -> Unit
) {
    var monthsText by remember(currentMonths) { mutableStateOf(currentMonths.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PaperSurface,
        shape = RoundedCornerShape(18.dp),
        title = { Text("Custom Payoff Horizon", style = MaterialTheme.typography.titleLarge, color = InkPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Enter any payoff duration between 1 and ${SsfLoanPayoffPlanner.MAX_TARGET_MONTHS} months (e.g. 48, 60, or 65).",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
                OutlinedTextField(
                    value = monthsText,
                    onValueChange = { txt -> monthsText = txt.filter { it.isDigit() }.take(3) },
                    label = { Text("Target Months (1–${SsfLoanPayoffPlanner.MAX_TARGET_MONTHS})") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = atelierTextFieldColors(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val m = monthsText.trim().toIntOrNull()?.coerceIn(1, SsfLoanPayoffPlanner.MAX_TARGET_MONTHS)
                        ?: currentMonths
                    onSave(m)
                },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = InkPrimary, contentColor = PaperOnInk)
            ) { Text("Apply") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = InkSecondary) }
        }
    )
}

@Composable
fun EditSsfRatesDialog(
    currentLoanRatePct: Double,
    currentSavingsRatePct: Double,
    onDismiss: () -> Unit,
    onSave: (loanRatePct: Double, savingsRatePct: Double) -> Unit
) {
    var loanRateText by remember(currentLoanRatePct) {
        mutableStateOf(String.format(Locale.US, "%.2f", currentLoanRatePct))
    }
    var savingsRateText by remember(currentSavingsRatePct) {
        mutableStateOf(String.format(Locale.US, "%.2f", currentSavingsRatePct))
    }
    val tfColors = atelierTextFieldColors()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PaperSurface,
        shape = RoundedCornerShape(18.dp),
        title = { Text("SSF Nepal Interest Rates", style = MaterialTheme.typography.titleLarge, color = InkPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Official FY 2083/84 SSF Nepal rates: Special Loan 4.70% p.a., Old-Age Retirement Savings 3.20% p.a.",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
                OutlinedTextField(
                    value = loanRateText,
                    onValueChange = { loanRateText = it },
                    label = { Text("Special Loan Rate (% p.a.)") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = tfColors,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = savingsRateText,
                    onValueChange = { savingsRateText = it },
                    label = { Text("SSF Savings Return (% p.a.)") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = tfColors,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(
                    onClick = {
                        loanRateText = String.format(Locale.US, "%.2f", SsfLoanPayoffPlanner.DEFAULT_LOAN_RATE_PCT)
                        savingsRateText = String.format(Locale.US, "%.2f", SsfLoanPayoffPlanner.DEFAULT_SAVINGS_RETURN_PCT)
                    },
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Text("Reset to FY 2083/84 Official (4.70% / 3.20%)", color = CobaltInk)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val loanR = loanRateText.trim().toDoubleOrNull()?.coerceIn(0.5, 25.0)
                        ?: SsfLoanPayoffPlanner.DEFAULT_LOAN_RATE_PCT
                    val savR = savingsRateText.trim().toDoubleOrNull()?.coerceIn(0.0, 20.0)
                        ?: SsfLoanPayoffPlanner.DEFAULT_SAVINGS_RETURN_PCT
                    onSave(loanR, savR)
                },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = InkPrimary, contentColor = PaperOnInk)
            ) { Text("Save Rates") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = InkSecondary) }
        }
    )
}
