package com.familywardrobe.app.ui.board

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.familywardrobe.app.data.local.ChatMessageEntity
import com.familywardrobe.app.domain.model.CardSpec
import com.familywardrobe.app.domain.model.FactReceiptCard
import com.familywardrobe.app.domain.model.IngestReceiptCard
import com.familywardrobe.app.domain.model.MessageRole
import com.familywardrobe.app.domain.model.MessageStatus
import com.familywardrobe.app.data.repo.ConversationRepository
import com.familywardrobe.app.ui.ComposerState
import com.familywardrobe.app.ui.MainUiState
import com.familywardrobe.app.ui.MainViewModel
import com.familywardrobe.app.ui.components.PhotoImage
import com.familywardrobe.app.ui.navigation.AppScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConversationSheet(
    state: MainUiState,
    composer: ComposerState,
    viewModel: MainViewModel,
    onCamera: () -> Unit,
    onPickImages: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val actions = remember(viewModel) {
        CardActions(
            onUndo = viewModel::undoInvocation,
            onOpenItem = {
                viewModel.closeConversation()
                viewModel.navigate(AppScreen.ItemDetail(it))
            },
            onOpenWardrobe = {
                viewModel.closeConversation()
                viewModel.navigate(it)
            },
            onConfirmCapture = viewModel::confirmReviewNow,
            onDiscardCapture = viewModel::discardReviewNow,
            onAcceptOutfit = viewModel::acceptOutfitCard,
            onSwapOutfit = viewModel::swapOutfitCard,
            onFeedbackOutfit = viewModel::feedbackOutfitCard
        )
    }
    val pendingCaptureIds = remember(state.captures) { state.captures.map { it.id }.toSet() }
    val messages = state.messages

    LaunchedEffect(messages.size, composer.busy) {
        delay(90)
        runCatching { scrollState.animateScrollTo(scrollState.maxValue) }
    }

    ModalBottomSheet(
        onDismissRequest = viewModel::closeConversation,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .imePadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("AI 输入", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "结果会沉淀到看板；也可以直接点看板上的模块",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (composer.progress != null && composer.busy) {
                    Text(composer.progress, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(6.dp))
                }
                IconButton(onClick = viewModel::closeConversation) {
                    Icon(Icons.Outlined.Close, contentDescription = "收起对话")
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (messages.isEmpty() && !composer.busy) {
                    WelcomePanel(
                        state = state,
                        onExample = { example ->
                            viewModel.updateComposerText(example)
                        },
                        onConfigure = {
                            viewModel.closeConversation()
                            viewModel.navigate(AppScreen.AiSettings)
                        }
                    )
                }
                messages.forEachIndexed { index, message ->
                    val previousUser = remember(message.id) {
                        messages.subList(0, index).lastOrNull { it.role == MessageRole.USER }
                    }
                    ChatMessageView(
                        message = message,
                        state = state,
                        actions = actions,
                        pendingCaptureIds = pendingCaptureIds,
                        onRetry = previousUser?.let { { viewModel.retryTurn(it.id) } }
                    )
                }
                if (composer.busy) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            composer.progress ?: "AI 正在处理…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = viewModel::cancelAi) { Text("取消") }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
            InputDock(
                composer = composer,
                viewModel = viewModel,
                onCamera = {
                    viewModel.closeConversation()
                    onCamera()
                },
                onPickImages = onPickImages,
                showConversationButton = false
            )
        }
    }
}

@Composable
private fun WelcomePanel(
    state: MainUiState,
    onExample: (String) -> Unit,
    onConfigure: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(18.dp)) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Icon(
                    Icons.Outlined.AddComment,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(10.dp).size(22.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
            Text("把照片、截图，或者一句话丢进来", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(4.dp))
            Text(
                "我会自动识别、清洗、归类；高置信度直接入库并给撤销，拿不准才问你一个问题。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            listOf(
                "女儿有什么厚外套？",
                "今天穿什么？",
                "全家有多少件衣服？",
                "女儿不喜欢高领"
            ).forEach { example ->
                TextButton(
                    onClick = { onExample(example) },
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                ) { Text("“$example”") }
            }
            if (state.aiCapability?.ok != true) {
                Spacer(Modifier.height(4.dp))
                OutlinedButton(onClick = onConfigure, modifier = Modifier.fillMaxWidth()) {
                    Text(if (state.aiCapability == null) "还没有通过 AI 能力检查，去配置" else "AI 能力检查没通过，去调整")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChatMessageView(
    message: ChatMessageEntity,
    state: MainUiState,
    actions: CardActions,
    pendingCaptureIds: Set<String>,
    onRetry: (() -> Unit)?
) {
    val attachments = ConversationRepository.decodeAttachments(message.attachmentsJson)
    val cards = ConversationRepository.decodeCards(message.cardsJson)
    val isUser = message.role == MessageRole.USER
    if (isUser) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.End
        ) {
            if (attachments.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    attachments.forEach { attachment ->
                        PhotoImage(attachment.path, Modifier.size(88.dp), corner = 16.dp)
                    }
                }
                if (message.text.isNotBlank()) Spacer(Modifier.height(4.dp))
            }
            if (message.text.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp),
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.fillMaxWidth(0.86f)
                ) {
                    Text(
                        message.text,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
        return
    }
    val failed = message.status == MessageStatus.FAILED || message.status == MessageStatus.CANCELLED
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.Start
    ) {
        if (message.role == MessageRole.ACTION) {
            Text(
                "看板已更新",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 4.dp, bottom = 2.dp)
            )
        }
        if (message.text.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp),
                color = if (failed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surface,
                contentColor = if (failed) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth(0.92f)
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(message.text, style = MaterialTheme.typography.bodyMedium)
                    if (failed && onRetry != null) {
                        TextButton(
                            onClick = onRetry,
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 0.dp, vertical = 2.dp)
                        ) { Text("重试这次输入") }
                    }
                }
            }
        }
        cards.forEach { card ->
            Spacer(Modifier.height(6.dp))
            CardView(
                card = card,
                invocationStatus = invocationIdOf(card)?.let { state.invocations[it]?.status },
                actions = actions,
                members = state.activeMembers,
                pendingCaptureIds = pendingCaptureIds
            )
        }
    }
}

private fun invocationIdOf(card: CardSpec): String? = when (card) {
    is IngestReceiptCard -> card.invocationId
    is FactReceiptCard -> card.invocationId
    else -> null
}
