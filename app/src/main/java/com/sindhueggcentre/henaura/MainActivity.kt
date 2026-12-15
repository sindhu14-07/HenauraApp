package com.sindhueggcentre.henaura

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sindhueggcentre.henaura.pwa.PwaConfig
import com.sindhueggcentre.henaura.pwa.PwaScreen
import com.sindhueggcentre.henaura.ui.theme.HenauraTheme

class MainActivity : ComponentActivity() {

    private var webView: WebView? = null
    private var initialUrlState by mutableStateOf(PwaConfig.BASE_URL)
    private var pendingFileCallback: ValueCallback<Array<Uri>>? = null

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val callback = pendingFileCallback ?: return@registerForActivityResult
        pendingFileCallback = null

        val uris: Array<Uri>? = if (result.resultCode == RESULT_OK) {
            val data = result.data
            val clipData = data?.clipData
            when {
                clipData != null && clipData.itemCount > 0 -> {
                    Array(clipData.itemCount) { index -> clipData.getItemAt(index).uri }
                }
                data?.data != null -> arrayOf(data.data!!)
                else -> WebChromeClient.FileChooserParams.parseResult(result.resultCode, data)
            }
        } else {
            null
        }
        callback.onReceiveValue(uris)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        initialUrlState = PwaConfig.resolveInitialUrl(intent?.dataString)
        val savedWebViewState = savedInstanceState?.getBundle(KEY_WEBVIEW_STATE)

        setContent {
            HenauraTheme {
                PwaScreen(
                    initialUrl = initialUrlState,
                    savedWebViewState = savedWebViewState,
                    onBindWebView = { bound -> webView = bound },
                    onShowFileChooser = ::launchFileChooser,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val resolved = PwaConfig.resolveInitialUrl(intent.dataString)
        if (resolved != PwaConfig.BASE_URL) {
            initialUrlState = resolved
        }
    }

    override fun onResume() {
        super.onResume()
        webView?.onResume()
    }

    override fun onPause() {
        webView?.onPause()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val webBundle = Bundle()
        webView?.saveState(webBundle)
        outState.putBundle(KEY_WEBVIEW_STATE, webBundle)
    }

    override fun onDestroy() {
        pendingFileCallback?.onReceiveValue(null)
        pendingFileCallback = null
        super.onDestroy()
    }

    private fun launchFileChooser(
        filePathCallback: ValueCallback<Array<Uri>>,
        fileChooserParams: WebChromeClient.FileChooserParams,
    ): Boolean {
        pendingFileCallback?.onReceiveValue(null)
        pendingFileCallback = filePathCallback

        return try {
            val intent = fileChooserParams.createIntent()
            fileChooserLauncher.launch(intent)
            true
        } catch (_: ActivityNotFoundException) {
            pendingFileCallback = null
            filePathCallback.onReceiveValue(null)
            false
        }
    }

    private companion object {
        const val KEY_WEBVIEW_STATE = "webview_state"
    }
}
