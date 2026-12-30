package com.familywardrobe.app.ui.wardrobe

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.http.SslError
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil3.compose.AsyncImage
import com.familywardrobe.app.data.link.ProductImageCandidate
import com.familywardrobe.app.data.link.ProductImageCandidates
import com.familywardrobe.app.data.link.ProductPageScan
import com.familywardrobe.app.ui.MainUiState
import com.familywardrobe.app.ui.MainViewModel
import com.familywardrobe.app.ui.components.ScreenTopBar
import com.familywardrobe.app.ui.navigation.AppScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

private suspend fun scanWebView(web: WebView): ProductPageScan {
    val value = suspendCancellableCoroutine<String?> { cont ->
        try {
            web.evaluateJavascript(ProductImageCandidates.EXTRACT_JS) { result ->
                if (cont.isActive) cont.resume(result)
            }
        } catch (e: Exception) {
            if (cont.isActive) cont.resume(null)
        }
    }
    return ProductImageCandidates.parseScan(value)
}

/**
 * In-app browser for product pages that cannot be fetched automatically (Taobao/Tmall/JD/1688
 * often need login or human verification). The user browses in a real WebView; once the page
 * finishes loading we collect candidate images from the rendered DOM and let the user pick one
 * as the item's cover. No credentials are read by the app — the user signs in on the page itself.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ProductImageBrowserScreen(state: MainUiState, viewModel: MainViewModel, screen: AppScreen.ProductImage) {
    val item = state.wardrobeItems.firstOrNull { it.id == screen.itemId }
    val startUrl = screen.url.trim().takeIf {
        it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true)
    }
    if (item == null || startUrl == null) {
        Column(Modifier.fillMaxSize()) {
            ScreenTopBar("从商品页取图", onBack = viewModel::back)
            Text("没有找到这件衣物，或商品链接无效。", modifier = Modifier.padding(24.dp))
        }
        return
    }

    val scope = rememberCoroutineScope()
    val webHolder = remember { mutableStateOf<WebView?>(null) }
    var loading by remember { mutableStateOf(true) }
    var pageTitle by remember { mutableStateOf<String?>(null) }
    var candidates by remember { mutableStateOf<List<ProductImageCandidate>>(emptyList()) }
    var selectedUrl by remember { mutableStateOf<String?>(null) }
    var loginGate by remember { mutableStateOf(false) }
    var detecting by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var pageLoads by remember { mutableStateOf(0) }
    var manualDetect by remember { mutableStateOf(0) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { CookieManager.getInstance().flush() }
            webHolder.value?.let { web ->
                runCatching {
                    web.stopLoading()
                    web.loadUrl("about:blank")
                    web.destroy()
                }
            }
            webHolder.value = null
        }
    }

    LaunchedEffect(pageLoads, manualDetect) {
        if (pageLoads == 0 && manualDetect == 0) return@LaunchedEffect
        val web = webHolder.value ?: return@LaunchedEffect
        detecting = true
        try {
            var found: List<ProductImageCandidate> = emptyList()
            var gate = false
            for (attempt in 0 until 3) {
                delay(if (attempt == 0) 1200 else 2000)
                val scan = scanWebView(web)
                if (scan.needsLoginOrVerify) { gate = true; break }
                if (scan.images.isNotEmpty()) { found = scan.images; break }
            }
            if (gate || found.isNotEmpty()) {
                loginGate = gate
                candidates = found
                selectedUrl = if (found.isEmpty()) {
                    null
                } else {
                    val current = selectedUrl
                    if (current != null && found.any { it.url == current }) current else found.first().url
                }
            }
        } finally {
            detecting = false
        }
    }

    // Login/verification pages usually update in place (no navigation event). While such a page
    // is showing, check gently; once the user signs in and product images appear, pick them up.
    LaunchedEffect(loginGate, pageLoads, manualDetect) {
        if (!loginGate) return@LaunchedEffect
        val web = webHolder.value ?: return@LaunchedEffect
        for (round in 0 until 20) {
            delay(3000)
            val scan = runCatching { scanWebView(web) }.getOrNull() ?: continue
            if (scan.needsLoginOrVerify) continue
            loginGate = false
            if (scan.images.isNotEmpty()) {
                candidates = scan.images
                selectedUrl = scan.images.first().url
            }
            break
        }
    }

    val statusText = when {
        loading -> "页面加载中…"
        detecting -> "正在识别页面图片…"
        loginGate -> "页面要求登录或验证：请先在页面中完成（登录状态会保留）；完成后会自动重新检测商品图，也可点「重新检测」。"
        candidates.isNotEmpty() -> "找到 ${candidates.size} 张候选图，点选一张后设为封面"
        pageTitle != null -> "暂未找到可用的大图。可向下滚动商品页后点「重新检测」。"
        else -> "正在打开页面…"
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("从商品页取图", onBack = viewModel::back)
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Text(
                "正在为：${item.name.take(28)}",
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Text(
                "在页面里查看商品详情。淘宝/天猫/京东等可能要求先登录或完成验证（直接在页面里操作即可，登录状态会保留）；页面加载完成后会自动找出商品图，点选一张设为封面。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (loading || detecting) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    statusText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                TextButton(onClick = { manualDetect += 1 }, enabled = !loading) { Text("重新检测") }
            }
            pageTitle?.let { title ->
                Text(
                    "页面：${title.take(42)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            error?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.databaseEnabled = true
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    settings.setSupportMultipleWindows(false)
                    settings.builtInZoomControls = false
                    settings.displayZoomControls = false
                    // Remove the WebView marker so mobile shopping pages serve the normal page.
                    settings.userAgentString = settings.userAgentString?.replace("; wv", "")
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            loading = true
                            error = null
                            candidates = emptyList()
                            selectedUrl = null
                            loginGate = false
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            loading = false
                            pageLoads += 1
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            err: WebResourceError?
                        ) {
                            if (request?.isForMainFrame == true) {
                                loading = false
                                error = "页面打开失败：${err?.description ?: "网络错误"}"
                            }
                        }

                        override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, err: SslError?) {
                            // Never continue past an invalid certificate for a shopping page.
                            handler?.cancel()
                            loading = false
                            error = "页面证书校验失败，已停止打开"
                        }

                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val scheme = request?.url?.scheme?.lowercase()
                            return scheme != "http" && scheme != "https"
                        }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onReceivedTitle(view: WebView?, title: String?) {
                            pageTitle = title?.takeIf { it.isNotBlank() }
                        }
                    }
                    webHolder.value = this
                    loadUrl(startUrl)
                }
            },
            modifier = Modifier.fillMaxWidth().weight(1f)
        )
        if (candidates.isNotEmpty()) {
            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(
                        "候选商品图（${candidates.size}）",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(candidates, key = { it.url }) { candidate ->
                            val selected = candidate.url == selectedUrl
                            AsyncImage(
                                model = candidate.url,
                                contentDescription = "候选商品图",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(76.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .border(
                                        if (selected) 2.dp else 1.dp,
                                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                        RoundedCornerShape(14.dp)
                                    )
                                    .clickable { selectedUrl = candidate.url }
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (selectedUrl == null) "点选一张候选图" else "已选 1 张；若不对可换一张",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                val url = selectedUrl ?: return@Button
                                saving = true
                                error = null
                                scope.launch {
                                    viewModel.setItemPhotoFromUrl(screen.itemId, url)
                                        .onSuccess {
                                            saving = false
                                            viewModel.notify("封面图已更新")
                                            viewModel.back()
                                        }
                                        .onFailure {
                                            saving = false
                                            error = it.message ?: "保存封面图失败"
                                        }
                                }
                            },
                            enabled = selectedUrl != null && !saving
                        ) {
                            if (saving) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(6.dp))
                                Text("保存中…")
                            } else {
                                Text("设为封面")
                            }
                        }
                    }
                }
            }
        }
    }
}
