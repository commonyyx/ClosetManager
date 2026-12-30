package com.familywardrobe.app.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.familywardrobe.app.ui.board.ConversationSheet
import com.familywardrobe.app.ui.board.DashboardScreen
import com.familywardrobe.app.ui.camera.CameraCaptureScreen
import com.familywardrobe.app.ui.members.MemberDetailScreen
import com.familywardrobe.app.ui.members.MemberFormScreen
import com.familywardrobe.app.ui.members.MemberListScreen
import com.familywardrobe.app.ui.navigation.AppScreen
import com.familywardrobe.app.ui.onboarding.OnboardingScreen
import com.familywardrobe.app.ui.orderimport.OrderImportScreen
import com.familywardrobe.app.ui.settings.AiSettingsScreen
import com.familywardrobe.app.ui.settings.SettingsScreen
import com.familywardrobe.app.ui.settings.WeatherScreen
import com.familywardrobe.app.ui.wardrobe.ItemDetailScreen
import com.familywardrobe.app.ui.wardrobe.ItemFormScreen
import com.familywardrobe.app.ui.wardrobe.ProductImageBrowserScreen
import com.familywardrobe.app.ui.wardrobe.WardrobeScreen

@Composable
fun AppRoot(viewModel: MainViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val composer by viewModel.composer.collectAsStateWithLifecycle()
    val screens by viewModel.screens.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showCamera by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.events.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(MainViewModel.MAX_ATTACHMENTS)
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.addImageUris(uris)
    }
    val pickImages: () -> Unit = {
        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    BackHandler(
        enabled = !showCamera && !composer.conversationOpen && screens.size > 1
    ) { viewModel.back() }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(Modifier.fillMaxSize()) {
        if (showCamera) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
            ) {
                CameraCaptureScreen(
                    createFile = viewModel::newCameraFile,
                    onCaptured = { uri ->
                        showCamera = false
                        viewModel.addImageUris(listOf(uri))
                    },
                    onDismiss = { showCamera = false },
                    onOpenGallery = {
                        showCamera = false
                        pickImages()
                    }
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
            ) {
                when {
                    state.loading -> LoadingScreen()
                    !state.prefs.onboardingCompleted -> OnboardingScreen(state, viewModel)
                    else -> {
                        val screen = screens.lastOrNull() ?: AppScreen.Home
                        if (screen == AppScreen.Home && state.activeMembers.isEmpty()) {
                            EmptyMembersGate(
                                onAdd = { viewModel.navigate(AppScreen.MemberForm()) },
                                onManage = { viewModel.navigate(AppScreen.MemberList) }
                            )
                        } else {
                            when (screen) {
                                AppScreen.Home -> DashboardScreen(
                                    state = state,
                                    composer = composer,
                                    viewModel = viewModel,
                                    onCamera = { showCamera = true },
                                    onPickImages = pickImages
                                )
                                is AppScreen.MemberForm -> MemberFormScreen(state, viewModel, screen)
                                AppScreen.MemberList -> MemberListScreen(state, viewModel)
                                is AppScreen.MemberDetail -> MemberDetailScreen(state, viewModel, screen.memberId)
                                is AppScreen.ItemForm -> ItemFormScreen(state, viewModel, screen)
                                is AppScreen.ItemDetail -> ItemDetailScreen(state, viewModel, screen.itemId)
                                is AppScreen.ProductImage -> ProductImageBrowserScreen(state, viewModel, screen)
                                is AppScreen.Wardrobe -> WardrobeScreen(state, viewModel, screen)
                                AppScreen.Settings -> SettingsScreen(state, viewModel)
                                AppScreen.AiSettings -> AiSettingsScreen(state, viewModel)
                                AppScreen.Weather -> WeatherScreen(state, viewModel)
                                AppScreen.OrderImport -> OrderImportScreen(state, viewModel)
                            }
                        }
                    }
                }
            }
            if (state.prefs.onboardingCompleted && composer.conversationOpen) {
                ConversationSheet(
                    state = state,
                    composer = composer,
                    viewModel = viewModel,
                    onCamera = { showCamera = true },
                    onPickImages = pickImages
                )
            }
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(bottom = 96.dp, start = 12.dp, end = 12.dp)
        )
        }
    }
}

@Composable
private fun LoadingScreen() {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator()
        Spacer(Modifier.height(12.dp))
        Text("正在打开衣橱…", style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun EmptyMembersGate(onAdd: () -> Unit, onManage: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = androidx.compose.foundation.shape.CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer
        ) {
            androidx.compose.material3.Icon(
                Icons.Outlined.Groups,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(20.dp)
            )
        }
        Spacer(Modifier.height(16.dp))
        Text("现在还没有家庭成员", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(6.dp))
        Text(
            "添加一位成员，衣橱、今日穿搭和衣橱观察才有归属；已归档的成员也可以在“家庭成员”里恢复。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(18.dp))
        Button(onClick = onAdd, modifier = Modifier.fillMaxWidth()) { Text("添加成员") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onManage, modifier = Modifier.fillMaxWidth()) { Text("查看和管理已归档成员") }
    }
}
