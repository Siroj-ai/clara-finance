package com.personalsecretary.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.personalsecretary.app.ai.PendingAdvisorAction
import com.personalsecretary.app.data.ChatMessage
import com.personalsecretary.app.data.ChatRole
import com.personalsecretary.app.data.SecretaryProfile
import com.personalsecretary.app.ui.components.AtelierHairline
import com.personalsecretary.app.ui.components.AtelierStatusPill
import com.personalsecretary.app.ui.components.formatExecutiveMarkdown
import com.personalsecretary.app.ui.theme.CobaltInk
import com.personalsecretary.app.ui.theme.CobaltPrimary
import com.personalsecretary.app.ui.theme.CobaltSoft
import com.personalsecretary.app.ui.theme.HairlineRule
import com.personalsecretary.app.ui.theme.InkMuted
import com.personalsecretary.app.ui.theme.InkPrimary
import com.personalsecretary.app.ui.theme.InkSecondary
import com.personalsecretary.app.ui.theme.IrisGlow
import com.personalsecretary.app.ui.theme.OchreSoft
import com.personalsecretary.app.ui.theme.OchreWarning
import com.personalsecretary.app.ui.theme.OlivePositive
import com.personalsecretary.app.ui.theme.OliveSoft
import com.personalsecretary.app.ui.theme.PaperOnInk
import com.personalsecretary.app.ui.theme.PaperSurface
import com.personalsecretary.app.ui.theme.SapphireMid
import com.personalsecretary.app.ui.theme.StoneSurface
import com.personalsecretary.app.ui.theme.TerracottaAlert
import com.personalsecretary.app.ui.theme.UltramarineDeep
import java.util.Locale

private data class StarterPromptTile(
    val title: String,
    val subtitle: String,
    val prompt: String,
    val icon: ImageVector
)

@Composable
fun ClaraScreen(
    profile: SecretaryProfile,
    messages: List<ChatMessage>,
    pendingActions: List<PendingAdvisorAction>,
    executingActionIds: Set<String>,
    streamingReply: String,
    isGenerating: Boolean,
    thinkingStatus: String? = null,
    engineStatusLabel: String,
    isAiReady: Boolean,
    onSendMessage: (String) -> Unit,
    onStopGeneration: () -> Unit,
    onClearChat: () -> Unit,
    onApproveAction: (String) -> Unit,
    onDismissAction: (String) -> Unit,
    onOpenStudio: () -> Unit
) {
    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    val starterTiles = remember {
        listOf(
            StarterPromptTile(
                title = "Month-End Forecast",
                subtitle = "Spend, balance & 3M path",
                prompt = "Predict my month-end spending, closing balance, and 3-to-6 month savings trajectory with concrete suggestions.",
                icon = Icons.Rounded.AutoAwesome
            ),
            StarterPromptTile(
                title = "Earnings vs. Spend",
                subtitle = "Debit Card income trends",
                prompt = "Analyze my Debit Card salary and side earnings trends compared to my monthly spending and suggest how much I can safely save.",
                icon = Icons.AutoMirrored.Rounded.TrendingUp
            ),
            StarterPromptTile(
                title = "Daily Velocity",
                subtitle = "Last 7 days vs daily cap",
                prompt = "Analyze my daily expenses over the last 7 days against my cap and suggest adjustments.",
                icon = Icons.Rounded.Insights
            ),
            StarterPromptTile(
                title = "SSF Loan Payoff",
                subtitle = "Plan using surplus",
                prompt = "Plan my SSF loan payoff using my forecasted monthly surplus.",
                icon = Icons.Rounded.AccountBalance
            )
        )
    }

    val quickFollowUps = remember {
        listOf(
            "Can I afford a Rs. 25,000 purchase this month?",
            "What recurring bills are still expected this month?",
            "How are my Debit Card earnings trending?",
            "Sync Google Sheet & check my balance"
        )
    }

    val isKeyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    LaunchedEffect(messages.size, isGenerating, isKeyboardOpen) {
        if (messages.isNotEmpty() || isGenerating) {
            val lastIdx = listState.layoutInfo.totalItemsCount - 1
            if (lastIdx >= 0) {
                listState.animateScrollToItem(lastIdx)
            }
        }
    }

    LaunchedEffect(streamingReply.length) {
        if (streamingReply.isNotEmpty()) {
            val lastIdx = listState.layoutInfo.totalItemsCount - 1
            if (lastIdx >= 0) {
                listState.scrollToItem(lastIdx)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(
                start = 18.dp,
                end = 18.dp,
                top = 14.dp,
                bottom = if (isKeyboardOpen) 10.dp else 92.dp
            )
    ) {
        // Editorial Masthead
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = profile.secretaryName,
                    style = MaterialTheme.typography.displayMedium,
                    color = InkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                AtelierStatusPill(
                    label = engineStatusLabel,
                    dotColor = if (isAiReady) OlivePositive else OchreWarning,
                    containerColor = if (isAiReady) OliveSoft else OchreSoft,
                    contentColor = if (isAiReady) OlivePositive else OchreWarning,
                    onClick = onOpenStudio
                )
            }
            if (messages.isNotEmpty()) {
                Surface(
                    onClick = onClearChat,
                    shape = CircleShape,
                    color = PaperSurface,
                    border = BorderStroke(1.dp, HairlineRule),
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Clear conversation",
                            tint = InkSecondary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        AtelierHairline()

        // Main Transcript or Zero-State Bento Welcome
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(vertical = 14.dp)
        ) {
            if (messages.isEmpty() && streamingReply.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // Monogram + Editorial Prompt
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp, bottom = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.linearGradient(
                                            colors = listOf(InkPrimary, UltramarineDeep, IrisGlow)
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = PaperOnInk,
                                    modifier = Modifier.size(25.dp)
                                )
                            }
                            Text(
                                text = "What shall we review, ${profile.userName}?",
                                style = MaterialTheme.typography.headlineMedium,
                                color = InkPrimary
                            )
                            Text(
                                text = "Ask about balances, daily velocity, merchant totals, or SSF loan scenarios.",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkMuted
                            )
                        }

                        // 2x2 Bento Starter Grid
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            starterTiles.chunked(2).forEach { pair ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(IntrinsicSize.Max),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    pair.forEach { tile ->
                                        Surface(
                                            onClick = { if (!isGenerating) onSendMessage(tile.prompt) },
                                            shape = RoundedCornerShape(14.dp),
                                            color = PaperSurface,
                                            border = BorderStroke(1.dp, HairlineRule),
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(14.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(
                                                    imageVector = tile.icon,
                                                    contentDescription = null,
                                                    tint = CobaltPrimary,
                                                    modifier = Modifier.size(19.dp)
                                                )
                                                Text(
                                                    text = tile.title,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = InkPrimary
                                                )
                                                Text(
                                                    text = tile.subtitle,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = InkMuted
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (!isAiReady) {
                            Surface(
                                onClick = onOpenStudio,
                                shape = RoundedCornerShape(12.dp),
                                color = CobaltSoft,
                                border = BorderStroke(1.dp, CobaltPrimary.copy(alpha = 0.25f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "Running in Deterministic SQL mode. Tap to add a Gemini API key or load a local .litertlm model in Studio.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = CobaltInk,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                        contentDescription = null,
                                        tint = CobaltInk,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Pending Action Authorization Slips
            items(pendingActions, key = { "pending_${it.id}" }) { action ->
                val isExecuting = action.id in executingActionIds
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = PaperSurface,
                    border = BorderStroke(1.dp, OchreWarning.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(15.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "APPROVAL REQUIRED",
                            style = MaterialTheme.typography.labelSmall,
                            color = OchreWarning,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = action.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = InkPrimary
                        )
                        Text(
                            text = action.summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkSecondary
                        )
                        Text(
                            text = "${profile.secretaryName} has not executed this yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkMuted
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onApproveAction(action.id) },
                                enabled = !isExecuting,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = InkPrimary,
                                    contentColor = PaperOnInk
                                )
                            ) {
                                if (isExecuting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(15.dp),
                                        strokeWidth = 2.dp,
                                        color = PaperOnInk
                                    )
                                } else {
                                    Text("Approve")
                                }
                            }
                            OutlinedButton(
                                onClick = { onDismissAction(action.id) },
                                enabled = !isExecuting,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, HairlineRule)
                            ) {
                                Text("Dismiss", color = InkSecondary)
                            }
                        }
                    }
                }
            }

            // Editorial Chat Messages
            items(messages, key = { it.id }) { msg ->
                EditorialChatItem(
                    message = msg,
                    assistantName = profile.secretaryName
                )
            }

            // Live Streaming Editorial Response
            if (isGenerating) {
                item(key = "streaming_live") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(2.5.dp)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(CobaltPrimary)
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(13.dp),
                                    strokeWidth = 2.dp,
                                    color = CobaltPrimary
                                )
                                Text(
                                    text = when {
                                        streamingReply.isNotEmpty() -> "${profile.secretaryName.uppercase(Locale.US)} · RESPONDING"
                                        !thinkingStatus.isNullOrBlank() -> thinkingStatus.uppercase(Locale.US)
                                        else -> "REVIEWING LEDGER..."
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CobaltInk
                                )
                            }
                            if (streamingReply.isNotEmpty()) {
                                Text(
                                    text = formatExecutiveMarkdown(
                                        raw = streamingReply,
                                        boldColor = InkPrimary,
                                        headingColor = CobaltInk
                                    ),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = InkPrimary
                                )
                            }
                        }
                    }
                }
            }

            item(key = "bottom_anchor") {
                Spacer(Modifier.height(4.dp))
            }
        }

        // Quick follow-up strip when conversation is active
        if (messages.isNotEmpty() && !isKeyboardOpen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                quickFollowUps.forEach { prompt ->
                    Surface(
                        onClick = { if (!isGenerating) onSendMessage(prompt) },
                        shape = CircleShape,
                        color = StoneSurface,
                        border = BorderStroke(1.dp, HairlineRule)
                    ) {
                        Text(
                            text = prompt,
                            style = MaterialTheme.typography.labelMedium,
                            color = InkSecondary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }

        // Elevated Pill Composer
        val submitDraft = {
            val text = draft.trim()
            if (text.isNotEmpty() && !isGenerating) {
                draft = ""
                onSendMessage(text)
            }
        }
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = PaperSurface,
            border = BorderStroke(1.dp, HairlineRule),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = {
                        Text(
                            text = "Ask ${profile.secretaryName} anything...",
                            color = InkMuted,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = InkPrimary),
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submitDraft() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent,
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedTextColor = InkPrimary,
                        unfocusedTextColor = InkPrimary,
                        cursorColor = CobaltPrimary
                    ),
                    modifier = Modifier.weight(1f)
                )

                if (isGenerating) {
                    Surface(
                        onClick = onStopGeneration,
                        shape = CircleShape,
                        color = TerracottaAlert,
                        modifier = Modifier.size(42.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Stop,
                                contentDescription = "Stop",
                                tint = PaperSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                } else {
                    val hasText = draft.isNotBlank()
                    Surface(
                        onClick = submitDraft,
                        enabled = hasText,
                        shape = CircleShape,
                        color = if (hasText) CobaltPrimary else StoneSurface,
                        modifier = Modifier.size(42.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = "Send",
                                tint = if (hasText) PaperSurface else InkMuted,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorialChatItem(
    message: ChatMessage,
    assistantName: String
) {
    if (message.role == ChatRole.USER) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            Surface(
                shape = RoundedCornerShape(
                    topStart = 18.dp,
                    topEnd = 18.dp,
                    bottomStart = 18.dp,
                    bottomEnd = 4.dp
                ),
                color = InkPrimary,
                modifier = Modifier.fillMaxWidth(0.84f)
            ) {
                Box(
                    modifier = Modifier.background(
                        Brush.linearGradient(
                            colors = listOf(InkPrimary, SapphireMid, UltramarineDeep)
                        )
                    )
                ) {
                    Text(
                        text = message.content,
                        style = MaterialTheme.typography.bodyMedium,
                        color = PaperOnInk,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
                    )
                }
            }
        }
    } else {
        // Borderless editorial column with a clean Cobalt margin rule
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(CobaltPrimary.copy(alpha = 0.65f))
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val speed = message.tokensPerSec?.let {
                    " · ${String.format(Locale.US, "%.1f", it)} TOK/S"
                }.orEmpty()
                Text(
                    text = "${assistantName.uppercase(Locale.US)} · ${message.engineTag.uppercase(Locale.US)}$speed",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val formatted = remember(message.content) {
                    formatExecutiveMarkdown(
                        raw = message.content,
                        boldColor = InkPrimary,
                        headingColor = CobaltInk
                    )
                }
                Text(
                    text = formatted,
                    style = MaterialTheme.typography.bodyLarge,
                    color = InkPrimary
                )
            }
        }
    }
}
