package com.sindhueggcentre.henaura.pwa

import android.os.Bundle
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.sindhueggcentre.henaura.R

@Composable
fun PwaScreen(
    initialUrl: String,
    savedWebViewState: Bundle?,
    onBindWebView: (WebView?) -> Unit,
    onShowFileChooser: (
        filePathCallback: android.webkit.ValueCallback<Array<android.net.Uri>>,
        fileChooserParams: android.webkit.WebChromeClient.FileChooserParams,
    ) -> Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var uiState by remember { mutableStateOf(PwaUiState(currentUrl = initialUrl)) }
    val isOnline by remember(context) { context.observeNetworkConnectivity() }
        .collectAsState(initial = context.isNetworkAvailable())

    val callbacks = remember(onShowFileChooser) {
        WebViewCallbacks(
            onStateUpdate = { reducer -> uiState = uiState.reducer() },
            onShowFileChooser = onShowFileChooser,
        )
    }

    val webView = remember(context) {
        createPwaWebView(context, callbacks).apply {
            val restored = savedWebViewState?.let { restoreState(it) }
            if (restored == null) {
                loadUrl(initialUrl)
            }
        }
    }

    DisposableEffect(webView) {
        onBindWebView(webView)
        onDispose {
            onBindWebView(null)
            webView.destroy()
        }
    }

    // Load new initialUrl if MainActivity receives a new deep-link intent
    LaunchedEffect(initialUrl) {
        if (initialUrl != uiState.currentUrl && initialUrl != PwaConfig.BASE_URL) {
            webView.loadUrl(initialUrl)
        }
    }

    // Automatically recover from an offline error screen once internet returns
    LaunchedEffect(isOnline, uiState.errorState) {
        val error = uiState.errorState
        if (isOnline && error != null && error.isOffline) {
            uiState = uiState.copy(errorState = null, isLoading = true)
            webView.loadUrl(error.failingUrl.ifBlank { PwaConfig.BASE_URL })
        }
    }

    BackHandler(enabled = uiState.canGoBack) {
        webView.goBack()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        AndroidView(
            factory = { webView },
            modifier = Modifier.fillMaxSize(),
        )

        if (uiState.isLoading && uiState.progress in 1..99 && uiState.errorState == null) {
            LinearProgressIndicator(
                progress = { uiState.progress / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .align(Alignment.TopCenter),
            )
        }

        uiState.errorState?.let { error ->
            PwaErrorOverlay(
                error = error,
                onRetry = {
                    uiState = uiState.copy(errorState = null, isLoading = true)
                    webView.loadUrl(error.failingUrl.ifBlank { PwaConfig.BASE_URL })
                },
                onGoHome = {
                    uiState = uiState.copy(errorState = null, isLoading = true)
                    webView.loadUrl(PwaConfig.BASE_URL)
                },
            )
        }

        AnimatedVisibility(
            visible = !uiState.hasCommittedFirstPage && uiState.errorState == null,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            PwaSplashOverlay()
        }

        if (!isOnline && uiState.errorState == null && uiState.hasCommittedFirstPage) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter),
            ) {
                Text(
                    text = stringResource(R.string.offline_title),
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun PwaSplashOverlay() {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.height(16.dp))
            CircularProgressIndicator(modifier = Modifier.size(32.dp))
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.loading_store),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PwaErrorOverlay(
    error: PwaErrorState,
    onRetry: () -> Unit,
    onGoHome: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(
                    if (error.isOffline) R.string.offline_title else R.string.error_title,
                ),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = if (error.isOffline || error.description.isBlank()) {
                    stringResource(R.string.offline_message)
                } else {
                    error.description
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onRetry) {
                    Text(text = stringResource(R.string.retry))
                }
                OutlinedButton(onClick = onGoHome) {
                    Text(text = stringResource(R.string.go_home))
                }
            }
        }
    }
}
