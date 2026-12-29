package com.familywardrobe.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.familywardrobe.app.ui.AppRoot
import com.familywardrobe.app.ui.MainViewModel
import com.familywardrobe.app.ui.theme.WardrobeTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels {
        MainViewModel.factory((application as WardrobeApp).container)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            WardrobeTheme {
                AppRoot(viewModel)
            }
        }
        handleShareIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
            ?: intent.getStringExtra(Intent.EXTRA_SUBJECT)
        val uris = mutableListOf<Uri>()
        if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)?.let { uris += it }
        } else {
            @Suppress("DEPRECATION")
            (intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri)?.let { uris += it }
        }
        intent.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i).uri?.let { uris += it }
            }
        }
        val uniqueUris = uris.distinct()
        if (!text.isNullOrBlank() || uniqueUris.isNotEmpty()) {
            viewModel.attachSharedPayload(text, uniqueUris)
            // Debug builds can be driven by `adb shell am start -a android.intent.action.SEND ... --ez debug_auto_send true`
            // so USB debugging without MIUI's input-injection permission can still exercise the real AI pipeline.
            // Normal shares (without this debug-only extra) keep waiting for the user to press send.
            if (BuildConfig.DEBUG && intent.getBooleanExtra(EXTRA_DEBUG_AUTO_SEND, false)) {
                viewModel.sendDraft()
            }
        }
        intent.removeExtra(Intent.EXTRA_TEXT)
        intent.removeExtra(Intent.EXTRA_SUBJECT)
        intent.removeExtra(Intent.EXTRA_STREAM)
        intent.clipData = null
    }

    companion object {
        private const val EXTRA_DEBUG_AUTO_SEND = "debug_auto_send"
    }
}
