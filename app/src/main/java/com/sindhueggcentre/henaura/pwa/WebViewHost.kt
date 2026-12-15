package com.sindhueggcentre.henaura.pwa

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Environment
import android.os.Message
import android.webkit.CookieManager
import android.webkit.ServiceWorkerController
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.core.net.toUri
import com.sindhueggcentre.henaura.R
import java.net.URISyntaxException

data class PwaErrorState(
    val failingUrl: String,
    val isOffline: Boolean,
    val description: String,
)

data class PwaUiState(
    val currentUrl: String = PwaConfig.BASE_URL,
    val pageTitle: String = "",
    val progress: Int = 0,
    val isLoading: Boolean = true,
    val hasCommittedFirstPage: Boolean = false,
    val canGoBack: Boolean = false,
    val errorState: PwaErrorState? = null,
)

class WebViewCallbacks(
    val onStateUpdate: (PwaUiState.() -> PwaUiState) -> Unit,
    val onShowFileChooser: (
        filePathCallback: ValueCallback<Array<Uri>>,
        fileChooserParams: WebChromeClient.FileChooserParams,
    ) -> Boolean,
)

@SuppressLint("SetJavaScriptEnabled")
fun createPwaWebView(
    context: Context,
    callbacks: WebViewCallbacks,
): WebView {
    configureServiceWorkers()

    return WebView(context).apply {
        val webView = this
        isFocusable = true
        isFocusableInTouchMode = true

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
        }

        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            allowFileAccess = false
            allowContentAccess = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            mediaPlaybackRequiresUserGesture = false
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true
        }

        webViewClient = createPwaWebViewClient(context, callbacks)
        webChromeClient = createPwaWebChromeClient(context, callbacks)
        setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            handleDownload(
                context = context,
                url = url,
                userAgent = userAgent,
                contentDisposition = contentDisposition,
                mimeType = mimeType,
            )
        }
    }
}

private fun configureServiceWorkers() {
    runCatching {
        ServiceWorkerController.getInstance().serviceWorkerWebSettings.apply {
            allowContentAccess = true
            allowFileAccess = false
            cacheMode = WebSettings.LOAD_DEFAULT
        }
    }
}

private fun createPwaWebViewClient(
    context: Context,
    callbacks: WebViewCallbacks,
): WebViewClient = object : WebViewClient() {

    override fun shouldOverrideUrlLoading(
        view: WebView,
        request: WebResourceRequest,
    ): Boolean {
        val url = request.url?.toString().orEmpty()
        return handleNavigation(context, view, url)
    }

    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        callbacks.onStateUpdate {
            copy(
                currentUrl = url ?: currentUrl,
                isLoading = true,
                progress = 10,
                errorState = null,
                canGoBack = view.canGoBack(),
            )
        }
    }

    override fun onPageCommitVisible(view: WebView, url: String?) {
        super.onPageCommitVisible(view, url)
        callbacks.onStateUpdate {
            copy(
                hasCommittedFirstPage = true,
                canGoBack = view.canGoBack(),
            )
        }
    }

    override fun onPageFinished(view: WebView, url: String?) {
        super.onPageFinished(view, url)
        CookieManager.getInstance().flush()
        callbacks.onStateUpdate {
            copy(
                currentUrl = url ?: currentUrl,
                isLoading = false,
                progress = 100,
                hasCommittedFirstPage = true,
                canGoBack = view.canGoBack(),
            )
        }
    }

    override fun onReceivedError(
        view: WebView,
        request: WebResourceRequest,
        error: WebResourceError,
    ) {
        super.onReceivedError(view, request, error)
        if (!request.isForMainFrame) return
        if (error.errorCode == ERROR_UNSUPPORTED_SCHEME) return

        val failingUrl = request.url?.toString() ?: PwaConfig.BASE_URL
        val offline = !context.isNetworkAvailable()
        callbacks.onStateUpdate {
            copy(
                isLoading = false,
                progress = 0,
                errorState = PwaErrorState(
                    failingUrl = failingUrl,
                    isOffline = offline,
                    description = error.description?.toString().orEmpty(),
                ),
                canGoBack = view.canGoBack(),
            )
        }
    }

    override fun onReceivedSslError(
        view: WebView,
        handler: SslErrorHandler,
        error: SslError,
    ) {
        handler.cancel()
    }
}

private fun createPwaWebChromeClient(
    context: Context,
    callbacks: WebViewCallbacks,
): WebChromeClient = object : WebChromeClient() {

    override fun onProgressChanged(view: WebView, newProgress: Int) {
        callbacks.onStateUpdate {
            copy(
                progress = newProgress,
                isLoading = newProgress < 100,
                hasCommittedFirstPage = hasCommittedFirstPage || newProgress >= 35,
                canGoBack = view.canGoBack(),
            )
        }
    }

    override fun onReceivedTitle(view: WebView, title: String?) {
        callbacks.onStateUpdate {
            copy(pageTitle = title.orEmpty())
        }
    }

    override fun onCreateWindow(
        view: WebView,
        isDialog: Boolean,
        isUserGesture: Boolean,
        resultMsg: Message?,
    ): Boolean {
        val extraUrl = view.hitTestResult.extra
        if (!extraUrl.isNullOrBlank()) {
            if (!handleNavigation(context, view, extraUrl)) {
                view.loadUrl(extraUrl)
            }
            return false
        }

        val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
        val popupWebView = WebView(view.context).apply {
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    popupView: WebView,
                    request: WebResourceRequest,
                ): Boolean {
                    val targetUrl = request.url?.toString().orEmpty()
                    if (targetUrl.isNotEmpty() && !handleNavigation(context, view, targetUrl)) {
                        view.loadUrl(targetUrl)
                    }
                    popupView.destroy()
                    return true
                }
            }
        }
        transport.webView = popupWebView
        resultMsg.sendToTarget()
        return true
    }

    override fun onShowFileChooser(
        webView: WebView,
        filePathCallback: ValueCallback<Array<Uri>>,
        fileChooserParams: FileChooserParams,
    ): Boolean {
        return callbacks.onShowFileChooser(filePathCallback, fileChooserParams)
    }
}

private fun handleNavigation(
    context: Context,
    webView: WebView,
    rawUrl: String,
): Boolean {
    return when (val action = PwaConfig.classifyUrl(rawUrl)) {
        NavigationAction.LoadInWebView -> false
        NavigationAction.Block -> true
        is NavigationAction.OpenExternalApp -> {
            openExternalUrl(context, action.rawUrl)
            true
        }
        is NavigationAction.HandleIntentUri -> {
            handleIntentUri(context, webView, action.rawUrl)
            true
        }
    }
}

private fun openExternalUrl(context: Context, rawUrl: String) {
    val intent = Intent(Intent.ACTION_VIEW, rawUrl.toUri()).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.no_app_found, Toast.LENGTH_SHORT).show()
    }
}

private fun handleIntentUri(context: Context, webView: WebView, rawUrl: String) {
    try {
        val intent = Intent.parseUri(rawUrl, Intent.URI_INTENT_SCHEME).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            component = null
            selector = null
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
            return
        } catch (_: ActivityNotFoundException) {
            val fallbackUrl = intent.getStringExtra("browser_fallback_url")
            if (!fallbackUrl.isNullOrBlank()) {
                when (PwaConfig.classifyUrl(fallbackUrl)) {
                    NavigationAction.LoadInWebView -> webView.loadUrl(fallbackUrl)
                    is NavigationAction.OpenExternalApp -> openExternalUrl(context, fallbackUrl)
                    is NavigationAction.HandleIntentUri,
                    NavigationAction.Block -> Unit
                }
                return
            }

            val packageName = intent.`package`
            if (!packageName.isNullOrBlank()) {
                openExternalUrl(context, "market://details?id=$packageName")
                return
            }
        }
    } catch (_: URISyntaxException) {
        // Fall through to toast below
    }
    Toast.makeText(context, R.string.no_app_found, Toast.LENGTH_SHORT).show()
}

private fun handleDownload(
    context: Context,
    url: String,
    userAgent: String,
    contentDisposition: String,
    mimeType: String,
) {
    val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
    val cookie = CookieManager.getInstance().getCookie(url)
    try {
        val request = DownloadManager.Request(url.toUri()).apply {
            setMimeType(mimeType)
            if (!cookie.isNullOrBlank()) {
                addRequestHeader("Cookie", cookie)
            }
            addRequestHeader("User-Agent", userAgent)
            setTitle(fileName)
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
        }
        val downloadManager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        downloadManager.enqueue(request)
        Toast.makeText(context, R.string.download_started, Toast.LENGTH_SHORT).show()
    } catch (_: Exception) {
        openExternalUrl(context, url)
    }
}
