package com.familywardrobe.app.ui.onboarding

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.familywardrobe.app.domain.model.MemberDraft
import com.familywardrobe.app.ui.MainUiState
import com.familywardrobe.app.ui.MainViewModel
import com.familywardrobe.app.ui.ai.AiSettingsContent
import com.familywardrobe.app.ui.members.MemberForm
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(state: MainUiState, viewModel: MainViewModel) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(state.activeMembers.isNotEmpty()) {
        if (state.activeMembers.isNotEmpty() && step == 0) step = 1
    }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            if (step == 0) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 28.dp)
                ) {
                    Column(Modifier.padding(horizontal = 24.dp)) {
                        Text(
                            "衣橱管家",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "先认识一下\n家里人",
                            style = MaterialTheme.typography.displayLarge,
                            fontFamily = FontFamily.Serif
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "只填称呼就能开始，其余资料想填再填。以后也可以随时在“家庭成员”里补充。",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    MemberForm(
                        initial = MemberDraft(),
                        submitLabel = "保存，继续",
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        busy = busy,
                        serverError = error,
                        onSubmit = { draft ->
                            if (!busy) {
                                busy = true
                                error = null
                                scope.launch {
                                    viewModel.createMember(draft)
                                        .onSuccess { step = 1 }
                                        .onFailure { error = it.message ?: "保存失败，请检查填写内容" }
                                    busy = false
                                }
                            }
                        }
                    )
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    Column(Modifier.padding(horizontal = 24.dp, vertical = 20.dp)) {
                        Text("第一步完成", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(6.dp))
                        Text("让看板更懂你", style = MaterialTheme.typography.headlineLarge)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "配置 AI 后，照片、截图、一句话都能从输入台丢进来，自动整理进衣橱。",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    AiSettingsContent(
                        state = state,
                        viewModel = viewModel,
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        onFinished = { viewModel.completeOnboarding() },
                        onSkip = { viewModel.completeOnboarding() }
                    )
                }
            }
        }
    }
}
