package com.familywardrobe.app.ui.board

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.familywardrobe.app.ui.ComposerState
import com.familywardrobe.app.ui.MainViewModel
import com.familywardrobe.app.ui.components.PhotoImage

/**
 * Bottom composer: one compact row (camera, gallery, text, send). Processing status and pending
 * attachments only appear when they exist, so the idle dock stays short and the board gets the
 * vertical space. Conversation history lives in the top bar.
 */
@Composable
fun InputDock(
    composer: ComposerState,
    viewModel: MainViewModel,
    onCamera: () -> Unit,
    onPickImages: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        shadowElevation = 8.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(top = 8.dp, bottom = 8.dp)
        ) {
            if (composer.busy || composer.importing) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (composer.busy) composer.progress ?: "AI 正在处理…" else "正在处理图片…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (composer.busy) {
                        TextButton(
                            onClick = viewModel::cancelAi,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) { Text("取消") }
                    }
                }
                if (composer.busy) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                }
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
                                modifier = Modifier.size(60.dp),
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
                    placeholder = {
                        Text(
                            if (composer.busy) "AI 正在处理，请稍候…" else "问衣橱，或记录一件衣服…",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    enabled = !composer.busy,
                    maxLines = 3,
                    shape = RoundedCornerShape(24.dp),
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
