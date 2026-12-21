package com.personalsecretary.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.personalsecretary.app.BuildConfig
import com.personalsecretary.app.ai.AdvisorBrainModes
import com.personalsecretary.app.ai.GeminiCloudAdvisorClient
import com.personalsecretary.app.ai.OpenAiCompatibleAdvisorClient
import com.personalsecretary.app.data.SecretaryProfile
import com.personalsecretary.app.ui.FileUiMetadata
import com.personalsecretary.app.ui.components.AtelierFilterChip
import com.personalsecretary.app.ui.components.AtelierHairline
import com.personalsecretary.app.ui.components.AtelierKickerRow
import com.personalsecretary.app.ui.components.AtelierSheet
import com.personalsecretary.app.ui.components.AtelierStatusPill
import com.personalsecretary.app.ui.components.AtelierSwitchRow
import com.personalsecretary.app.ui.components.atelierTextFieldColors
import com.personalsecretary.app.ui.inspectFilesForUi
import com.personalsecretary.app.ui.theme.CobaltInk
import com.personalsecretary.app.ui.theme.CobaltPrimary
import com.personalsecretary.app.ui.theme.CobaltSoft
import com.personalsecretary.app.ui.theme.HairlineRule
import com.personalsecretary.app.ui.theme.InkMuted
import com.personalsecretary.app.ui.theme.InkPrimary
import com.personalsecretary.app.ui.theme.InkSecondary
import com.personalsecretary.app.ui.theme.OchreSoft
import com.personalsecretary.app.ui.theme.OchreWarning
import com.personalsecretary.app.ui.theme.OlivePositive
import com.personalsecretary.app.ui.theme.OliveSoft
import com.personalsecretary.app.ui.theme.PaperOnInk
import com.personalsecretary.app.ui.theme.PaperSurface
import com.personalsecretary.app.ui.theme.StoneSurface
import com.personalsecretary.app.update.OtaUpdateState
import java.io.File

@Composable
fun StudioScreen(
    profile: SecretaryProfile,
    detectedModelFiles: List<File>,
    engineStatusLabel: String,
    isModelLoading: Boolean,
    isGemmaLoaded: Boolean,
    isTestingGeminiKey: Boolean = false,
    isTestingOpenAiKey: Boolean = false,
    modelImportProgress: String?,
    otaState: OtaUpdateState,
    statusToast: String?,
    onSaveProfile: (SecretaryProfile) -> Unit,
    onSyncDayBook: () -> Unit,
    onImportCsvPicker: () -> Unit,
    onPickLiteRtModel: () -> Unit,
    onScanModels: () -> Unit,
    onSelectModelPath: (String) -> Unit,
    onLoadGemma: () -> Unit,
    onUnloadGemma: () -> Unit,
    onTestGeminiConnection: (String, String) -> Unit = { _, _ -> },
    onTestOpenAiConnection: (String, String, String) -> Unit = { _, _, _ -> },
    onCheckForUpdate: () -> Unit,
    onDownloadAndInstallUpdate: () -> Unit
) {
    var userName by remember(profile.userName) { mutableStateOf(profile.userName) }
    var assistantName by remember(profile.secretaryName) { mutableStateOf(profile.secretaryName) }
    var appsScriptUrl by remember(profile.appsScriptUrl) { mutableStateOf(profile.appsScriptUrl) }
    var spreadsheetId by remember(profile.spreadsheetId) { mutableStateOf(profile.spreadsheetId) }
    var monthlyBudget by remember(profile.monthlySpendBudget) { mutableStateOf(profile.monthlySpendBudget.toInt().toString()) }
    var financialGoals by remember(profile.financialGoals) { mutableStateOf(profile.financialGoals) }
    var customNotes by remember(profile.customDossierNotes) { mutableStateOf(profile.customDossierNotes) }
    var githubRepo by remember(profile.githubRepo) { mutableStateOf(profile.githubRepo) }
    var githubToken by remember(profile.githubToken) { mutableStateOf(profile.githubToken) }
    var geminiApiKey by remember(profile.geminiApiKey) { mutableStateOf(profile.geminiApiKey) }
    var showGeminiKey by remember { mutableStateOf(false) }
    var openAiBaseUrl by remember(profile.openAiBaseUrl) { mutableStateOf(profile.openAiBaseUrl) }
    var openAiApiKey by remember(profile.openAiApiKey) { mutableStateOf(profile.openAiApiKey) }
    var openAiModelName by remember(profile.openAiModelName) { mutableStateOf(profile.openAiModelName) }
    var showOpenAiKey by remember { mutableStateOf(false) }

    val metadataPaths = remember(detectedModelFiles) { detectedModelFiles.map { it.absolutePath }.toSet() }
    val fileMetadata by produceState<Map<String, FileUiMetadata>>(
        initialValue = emptyMap(),
        metadataPaths
    ) {
        value = inspectFilesForUi(metadataPaths)
    }
    val tfColors = atelierTextFieldColors()

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = navBottom + 104.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Editorial Masthead
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "PREFERENCES & ENGINES",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkMuted
                    )
                    Text(
                        text = "Studio",
                        style = MaterialTheme.typography.displayMedium,
                        color = InkPrimary
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = StoneSurface,
                    border = BorderStroke(1.dp, HairlineRule)
                ) {
                    Text(
                        text = "v${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkSecondary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        if (!statusToast.isNullOrBlank()) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CobaltSoft,
                    border = BorderStroke(1.dp, CobaltPrimary.copy(alpha = 0.30f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = statusToast,
                        style = MaterialTheme.typography.bodySmall,
                        color = CobaltInk,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }
        }

        // 01 // INTELLIGENCE
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AtelierKickerRow(
                    kicker = "01 // INTELLIGENCE",
                    trailing = {
                        AtelierStatusPill(
                            label = engineStatusLabel,
                            dotColor = if (isGemmaLoaded || profile.geminiApiKey.isNotBlank() || profile.openAiBaseUrl.isNotBlank()) OlivePositive else OchreWarning,
                            containerColor = if (isGemmaLoaded || profile.geminiApiKey.isNotBlank() || profile.openAiBaseUrl.isNotBlank()) OliveSoft else OchreSoft,
                            contentColor = if (isGemmaLoaded || profile.geminiApiKey.isNotBlank() || profile.openAiBaseUrl.isNotBlank()) OlivePositive else OchreWarning
                        )
                    }
                )
                AtelierSheet {
                    Text(
                        text = "Advisor Brain Mode",
                        style = MaterialTheme.typography.titleSmall,
                        color = InkPrimary
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AdvisorBrainModes.ALL.forEach { (mode, label) ->
                            AtelierFilterChip(
                                selected = profile.advisorBrainMode.equals(mode, ignoreCase = true),
                                label = label,
                                onClick = { onSaveProfile(profile.copy(advisorBrainMode = mode)) }
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Cloud modes transmit your question and selected ledger context to your provider. Offline LiteRT-LM runs 100% on-device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted
                    )

                    val showGeminiPanel = profile.advisorBrainMode.equals(AdvisorBrainModes.AUTO, ignoreCase = true) ||
                        profile.advisorBrainMode.equals(AdvisorBrainModes.GEMINI_CLOUD, ignoreCase = true)
                    val showOpenAiPanel = profile.advisorBrainMode.equals(AdvisorBrainModes.OPENAI_COMPATIBLE, ignoreCase = true) ||
                        (profile.advisorBrainMode.equals(AdvisorBrainModes.AUTO, ignoreCase = true) && profile.openAiApiKey.isNotBlank())

                    if (showGeminiPanel) {
                        Spacer(Modifier.height(14.dp))
                        AtelierHairline()
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "Gemini Cloud (BYOK)",
                            style = MaterialTheme.typography.titleSmall,
                            color = InkPrimary
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Frontier reasoning paired with local SQLite SQL & Day Book actions. Free keys at aistudio.google.com.",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkMuted
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = geminiApiKey,
                            onValueChange = { geminiApiKey = it },
                            label = { Text("Gemini API Key (encrypted on device)") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            colors = tfColors,
                            visualTransformation = if (showGeminiKey) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showGeminiKey = !showGeminiKey }) {
                                    Icon(
                                        imageVector = if (showGeminiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = if (showGeminiKey) "Hide API key" else "Show API key",
                                        tint = InkMuted
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            GeminiCloudAdvisorClient.PRESET_MODELS.forEach { (modelId, label) ->
                                AtelierFilterChip(
                                    selected = profile.geminiModelName == modelId,
                                    label = label,
                                    selectedContainerColor = CobaltPrimary,
                                    selectedLabelColor = PaperSurface,
                                    onClick = { onSaveProfile(profile.copy(geminiModelName = modelId)) }
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { onSaveProfile(profile.copy(geminiApiKey = geminiApiKey.trim())) },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, HairlineRule),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = if (geminiApiKey.isBlank() && profile.geminiApiKey.isNotBlank()) "Clear Key" else "Save Key",
                                    color = InkPrimary,
                                    maxLines = 1
                                )
                            }
                            Button(
                                onClick = {
                                    val cleanKey = geminiApiKey.trim()
                                    onSaveProfile(profile.copy(geminiApiKey = cleanKey))
                                    onTestGeminiConnection(cleanKey, profile.geminiModelName)
                                },
                                enabled = !isTestingGeminiKey && geminiApiKey.trim().isNotEmpty(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = InkPrimary,
                                    contentColor = PaperOnInk
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                if (isTestingGeminiKey) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = PaperOnInk)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Testing...")
                                } else {
                                    Text("Test Gemini", maxLines = 1)
                                }
                            }
                        }
                    }

                    if (showOpenAiPanel) {
                        Spacer(Modifier.height(14.dp))
                        AtelierHairline()
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "OpenAI-Compatible Endpoint",
                            style = MaterialTheme.typography.titleSmall,
                            color = InkPrimary
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "OpenRouter, OpenAI, Groq, or local LAN Ollama using the same local SQL tools.",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkMuted
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OpenAiCompatibleAdvisorClient.PROVIDER_PRESETS.forEach { (label, presetUrl, presetModel) ->
                                AtelierFilterChip(
                                    selected = openAiBaseUrl.trim().equals(presetUrl, ignoreCase = true),
                                    label = label,
                                    selectedContainerColor = CobaltPrimary,
                                    selectedLabelColor = PaperSurface,
                                    onClick = {
                                        openAiBaseUrl = presetUrl
                                        openAiModelName = presetModel
                                        onSaveProfile(profile.copy(openAiBaseUrl = presetUrl, openAiModelName = presetModel))
                                    }
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = openAiBaseUrl,
                            onValueChange = { openAiBaseUrl = it },
                            label = { Text("Base URL (HTTPS or trusted LAN http://)") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            colors = tfColors,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = openAiModelName,
                            onValueChange = { openAiModelName = it },
                            label = { Text("Model ID (e.g. gpt-4.1-mini, claude-sonnet-4)") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            colors = tfColors,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = openAiApiKey,
                            onValueChange = { openAiApiKey = it },
                            label = { Text("API Key (optional for local Ollama)") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            colors = tfColors,
                            visualTransformation = if (showOpenAiKey) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showOpenAiKey = !showOpenAiKey }) {
                                    Icon(
                                        imageVector = if (showOpenAiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = if (showOpenAiKey) "Hide API key" else "Show API key",
                                        tint = InkMuted
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    onSaveProfile(
                                        profile.copy(
                                            openAiBaseUrl = openAiBaseUrl.trim(),
                                            openAiApiKey = openAiApiKey.trim(),
                                            openAiModelName = openAiModelName.trim()
                                        )
                                    )
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, HairlineRule),
                                modifier = Modifier.weight(1f)
                            ) { Text("Save Config", color = InkPrimary, maxLines = 1) }
                            Button(
                                onClick = {
                                    val u = openAiBaseUrl.trim()
                                    val k = openAiApiKey.trim()
                                    val m = openAiModelName.trim()
                                    onSaveProfile(profile.copy(openAiBaseUrl = u, openAiApiKey = k, openAiModelName = m))
                                    onTestOpenAiConnection(u, k, m)
                                },
                                enabled = !isTestingOpenAiKey && openAiBaseUrl.trim().isNotEmpty(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = InkPrimary,
                                    contentColor = PaperOnInk
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                if (isTestingOpenAiKey) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = PaperOnInk)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Testing...")
                                } else {
                                    Text("Test API", maxLines = 1)
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    AtelierHairline()
                    Spacer(Modifier.height(14.dp))

                    Text(
                        text = "Offline LiteRT-LM Model",
                        style = MaterialTheme.typography.titleSmall,
                        color = InkPrimary
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = if (profile.modelPath.isNotBlank()) profile.modelPath else "No .litertlm checkpoint selected. Pick gemma-4-E4B-it.litertlm from storage.",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkSecondary
                    )
                    if (!modelImportProgress.isNullOrBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(modelImportProgress, style = MaterialTheme.typography.labelMedium, color = CobaltInk)
                    }

                    if (detectedModelFiles.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        detectedModelFiles.forEach { file ->
                            val sizeMb = fileMetadata[file.absolutePath]?.lengthBytes?.div(1024L * 1024L)
                            OutlinedButton(
                                onClick = { onSelectModelPath(file.absolutePath) },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, HairlineRule),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp)
                            ) {
                                Text(
                                    text = if (sizeMb != null) "${file.name} ($sizeMb MB)" else "${file.name} (checking…)",
                                    color = InkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    AtelierSwitchRow(
                        title = "GPU Acceleration (Adreno 830)",
                        subtitle = "Fastest local inference; switch off for stricter CPU decoding",
                        checked = profile.preferGpuBackend,
                        onCheckedChange = { onSaveProfile(profile.copy(preferGpuBackend = it)) }
                    )
                    AtelierHairline(modifier = Modifier.padding(vertical = 4.dp))
                    AtelierSwitchRow(
                        title = "Auto-load model on startup",
                        subtitle = "Keeps offline advisor warm across app switches",
                        checked = profile.autoLoadModelOnStart,
                        onCheckedChange = { onSaveProfile(profile.copy(autoLoadModelOnStart = it)) }
                    )

                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onPickLiteRtModel,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, HairlineRule),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = InkPrimary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Pick Model", color = InkPrimary, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onScanModels,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, HairlineRule),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Scan Storage", color = InkPrimary, maxLines = 1)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onLoadGemma,
                            enabled = !isModelLoading && profile.modelPath.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = CobaltPrimary, contentColor = PaperSurface),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (isModelLoading) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = PaperSurface)
                                Spacer(Modifier.width(6.dp))
                                Text("Loading...")
                            } else {
                                Text(if (isGemmaLoaded) "Reload Engine" else "Load Gemma 4 E4B")
                            }
                        }
                        if (isGemmaLoaded) {
                            OutlinedButton(
                                onClick = onUnloadGemma,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, HairlineRule)
                            ) { Text("Unload", color = InkSecondary) }
                        }
                    }
                }
            }
        }

        // 02 // DAY BOOK BRIDGE
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AtelierKickerRow(kicker = "02 // DAY BOOK BRIDGE")
                AtelierSheet {
                    Text(
                        text = "Google Sheets & File Import",
                        style = MaterialTheme.typography.titleSmall,
                        color = InkPrimary
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Connect your DayBookTracker Apps Script URL or import CSV / TSV / JSON.",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = appsScriptUrl,
                        onValueChange = { appsScriptUrl = it },
                        label = { Text("Apps Script Web App URL") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = spreadsheetId,
                        onValueChange = { spreadsheetId = it },
                        label = { Text("Spreadsheet ID / URL (optional CSV fallback)") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    AtelierSwitchRow(
                        title = "Auto-sync Google Sheets",
                        subtitle = "Pulls new rows on app open & hourly in background",
                        checked = profile.autoSyncDayBook,
                        onCheckedChange = { onSaveProfile(profile.copy(autoSyncDayBook = it)) }
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                onSaveProfile(
                                    profile.copy(
                                        appsScriptUrl = appsScriptUrl.trim(),
                                        spreadsheetId = spreadsheetId.trim()
                                    )
                                )
                                onSyncDayBook()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = InkPrimary, contentColor = PaperOnInk),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Save & Sync")
                        }
                        OutlinedButton(
                            onClick = onImportCsvPicker,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, HairlineRule),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.UploadFile, contentDescription = null, tint = InkPrimary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Import File", color = InkPrimary)
                        }
                    }
                }
            }
        }

        // 03 // PROFILE & BUDGET
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AtelierKickerRow(kicker = "03 // PROFILE & TARGETS")
                AtelierSheet {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = userName,
                            onValueChange = { userName = it },
                            label = { Text("Your Name") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            colors = tfColors,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = assistantName,
                            onValueChange = { assistantName = it },
                            label = { Text("Assistant Name") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            colors = tfColors,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = monthlyBudget,
                        onValueChange = { monthlyBudget = it.filter { c -> c.isDigit() } },
                        label = { Text("Monthly Budget (${profile.currencySymbol})") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = financialGoals,
                        onValueChange = { financialGoals = it },
                        label = { Text("Financial Priorities") },
                        maxLines = 3,
                        shape = RoundedCornerShape(10.dp),
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = customNotes,
                        onValueChange = { customNotes = it },
                        label = { Text("Personal Financial Context") },
                        maxLines = 4,
                        shape = RoundedCornerShape(10.dp),
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = {
                            onSaveProfile(
                                profile.copy(
                                    userName = userName.trim().ifBlank { "Owner" },
                                    secretaryName = assistantName.trim().ifBlank { "Clara" },
                                    appsScriptUrl = appsScriptUrl.trim(),
                                    spreadsheetId = spreadsheetId.trim(),
                                    monthlySpendBudget = monthlyBudget.toDoubleOrNull()?.coerceAtLeast(1000.0) ?: profile.monthlySpendBudget,
                                    financialGoals = financialGoals.trim(),
                                    customDossierNotes = customNotes.trim()
                                )
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = InkPrimary, contentColor = PaperOnInk),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Save Profile")
                    }
                }
            }
        }

        // 04 // OVER-THE-AIR UPDATES
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AtelierKickerRow(
                    kicker = "04 // GITHUB OTA UPDATES",
                    trailing = {
                        Text(
                            text = "BUILD ${BuildConfig.VERSION_CODE}",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkMuted
                        )
                    }
                )
                AtelierSheet(
                    borderColor = if (otaState.availableRelease != null) CobaltPrimary.copy(alpha = 0.5f) else HairlineRule
                ) {
                    OutlinedTextField(
                        value = githubRepo,
                        onValueChange = { githubRepo = it },
                        label = { Text("GitHub Repository (owner/repo)") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = githubToken,
                        onValueChange = { githubToken = it },
                        label = { Text("Read-only GitHub PAT (blank for public repo)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    AtelierSwitchRow(
                        title = "Auto-check on app launch",
                        checked = profile.autoCheckUpdates,
                        onCheckedChange = { onSaveProfile(profile.copy(autoCheckUpdates = it)) }
                    )

                    if (!otaState.statusMessage.isNullOrBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = otaState.statusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (otaState.availableRelease != null) OlivePositive else InkSecondary
                        )
                    }

                    val release = otaState.availableRelease
                    if (release != null) {
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = StoneSurface,
                            border = BorderStroke(1.dp, HairlineRule),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "${release.title} (v${release.versionName})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = CobaltInk
                                )
                                Text(
                                    text = release.releaseNotes.take(400),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkSecondary
                                )
                                if (release.expectedSha256 != null) {
                                    Text(
                                        text = "SHA-256 verified release",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = OlivePositive
                                    )
                                }
                            }
                        }
                    }

                    if (otaState.isDownloading) {
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { otaState.downloadProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                            color = CobaltPrimary,
                            trackColor = StoneSurface
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Downloading ${(otaState.downloadProgress * 100).toInt()}%...",
                            style = MaterialTheme.typography.labelSmall,
                            color = CobaltInk
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                onSaveProfile(
                                    profile.copy(
                                        githubRepo = githubRepo.trim(),
                                        githubToken = githubToken.trim()
                                    )
                                )
                                onCheckForUpdate()
                            },
                            enabled = !otaState.isChecking && !otaState.isDownloading,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, HairlineRule),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (otaState.isChecking) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = CobaltPrimary)
                                Spacer(Modifier.width(6.dp))
                                Text("Checking...", color = InkPrimary)
                            } else {
                                Text("Check Updates", color = InkPrimary)
                            }
                        }
                        if (release != null) {
                            Button(
                                onClick = onDownloadAndInstallUpdate,
                                enabled = !otaState.isDownloading,
                                colors = ButtonDefaults.buttonColors(containerColor = CobaltPrimary, contentColor = PaperSurface),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (otaState.downloadedApkPath != null) "Install Update" else "Download")
                            }
                        }
                    }
                }
            }
        }
    }
}
