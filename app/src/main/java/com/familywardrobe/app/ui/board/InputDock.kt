package com.familywardrobe.app.ui.board

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.familywardrobe.app.ui.ComposerState
import com.familywardrobe.app.ui.MainViewModel
import com.familywardrobe.app.ui.components.PhotoImage

@Composable
fun InputDock(
    composer: ComposerState,
    viewModel: MainViewModel,
    onCamera: () -> Unit,
    onPickImages: () -> Unit,
    modifier: Modifier = Modifier,
    showConversationButton: Boolean = true
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        shadowElevation = 8.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "AI 输入",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 4.dp)
                )
                if (composer.busy) {
                    Spacer(Modifier.width(10.dp))
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        composer.progress ?: "正在处理…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = viewModel::cancelAi) { Text("取消") }
                } else if (composer.importing) {
                    Spacer(Modifier.width(10.dp))
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "正在处理图片…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                    if (showConversationButton) {
                        TextButton(
                            onClick = viewModel::openConversation,
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Icon(Icons.Outlined.Forum, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("最近对话")
                        }
                    }
                }
            }
            if (composer.busy) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }
            if (composer.attachments.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)
                ) {
                    items(composer.attachments, key = { it.id }) { attachment ->
                        Box {
                            PhotoImage(
                                path = attachment.path,
                                modifier = Modifier.size(64.dp),
                                corner = 14.dp
                            )
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                                modifier = Modifier.align(Alignment.TopEnd).padding(2.dp)
                            ) {
                                IconButton(
                                    onClick = { viewModel.removeAttachment(attachment.id) },
                                    enabled = !composer.busy,
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(Icons.Outlined.Close, contentDescription = "移除图片", modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom
            ) {
                IconButton(
                    onClick = onCamera,
                    enabled = !composer.busy && !composer.importing
                ) {
                    Icon(Icons.Outlined.CameraAlt, contentDescription = "拍照")
                }
                IconButton(
                    onClick = onPickImages,
                    enabled = !composer.busy && !composer.importing
                ) {
                    Icon(Icons.Outlined.Image, contentDescription = "从相册或截图选择")
                }
                OutlinedTextField(
                    value = composer.text,
                    onValueChange = viewModel::updateComposerText,
                    placeholder = { Text(if (composer.busy) "AI 正在处理，请稍候…" else "丢张图、说一句，或者问衣橱…") },
                    enabled = !composer.busy,
                    maxLines = 3,
                    shape = RoundedCornerShape(22.dp),
                    textStyle = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(4.dp))
                if (composer.busy) {
                    IconButton(onClick = viewModel::cancelAi) {
                        Icon(Icons.Outlined.StopCircle, contentDescription = "取消处理", tint = MaterialTheme.colorScheme.error)
                    }
                } else {
                    FilledIconButton(
                        onClick = viewModel::sendDraft,
                        enabled = !composer.importing && (composer.text.isNotBlank() || composer.attachments.isNotEmpty())
                    ) {
                        Icon(Icons.Outlined.Send, contentDescription = "发送给 AI")
                    }
                }
            }
        }
    }
}
