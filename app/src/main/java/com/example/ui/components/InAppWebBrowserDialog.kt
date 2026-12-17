package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.util.LinkPreviewHelper
import com.example.util.SocialBridge
import kotlinx.coroutines.launch

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InAppWebBrowserDialog(
    initialUrl: String,
    onBookmarkUrl: ((title: String, url: String) -> Unit)? = null,
    onShareToExternalChannel: ((url: String) -> Unit)? = null,
    onAnalyzeWithAi: (suspend (url: String, title: String, desc: String) -> String)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val safeStartUrl = remember(initialUrl) {
        val trimmed = initialUrl.trim()
        if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) trimmed
        else "https://$trimmed"
    }

    var currentUrl by remember { mutableStateOf(safeStartUrl) }
    var pageTitle by remember { mutableStateOf(LinkPreviewHelper.extractDomain(safeStartUrl)) }
    var progress by remember { mutableStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var aiInsight by remember { mutableStateOf<String?>(null) }
    var isAnalyzing by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                Column {
                    TopAppBar(
                        navigationIcon = {
                            IconButton(onClick = onDismiss) {
                                Icon(Icons.Default.Close, contentDescription = "Close Browser")
                            }
                        },
                        title = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (currentUrl.startsWith("https://", true)) Icons.Default.Lock else Icons.Default.Public,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = if (currentUrl.startsWith("https://", true)) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Column {
                                    Text(
                                        text = pageTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = LinkPreviewHelper.extractDomain(currentUrl),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        },
                        actions = {
                            if (onAnalyzeWithAi != null) {
                                IconButton(onClick = {
                                    if (!isAnalyzing) {
                                        scope.launch {
                                            isAnalyzing = true
                                            aiInsight = onAnalyzeWithAi(currentUrl, pageTitle, "")
                                            isAnalyzing = false
                                        }
                                    }
                                }) {
                                    if (isAnalyzing) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    } else {
                                        Icon(Icons.Default.AutoAwesome, contentDescription = "AI Link Insight")
                                    }
                                }
                            }
                            IconButton(onClick = {
                                try {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl)).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                    )
                                } catch (_: Exception) {
                                    scope.launch { snackbarHostState.showSnackbar("No external browser found.") }
                                }
                            }) {
                                Icon(Icons.Default.OpenInNew, contentDescription = "Open in Browser")
                            }
                        }
                    )
                    if (progress in 1..99) {
                        LinearProgressIndicator(
                            progress = { progress / 100f },
                            modifier = Modifier.fillMaxWidth().height(3.dp)
                        )
                    }
                }
            },
            bottomBar = {
                Surface(tonalElevation = 4.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { webViewRef?.goBack() },
                            enabled = canGoBack
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                        IconButton(
                            onClick = { webViewRef?.goForward() },
                            enabled = canGoForward
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Forward")
                        }
                        IconButton(onClick = { webViewRef?.reload() }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Reload")
                        }
                        IconButton(onClick = {
                            clipboard.setText(AnnotatedString(currentUrl))
                            scope.launch { snackbarHostState.showSnackbar("Link copied!") }
                        }) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy Link")
                        }
                        if (onBookmarkUrl != null) {
                            IconButton(onClick = {
                                onBookmarkUrl(pageTitle, currentUrl)
                                scope.launch { snackbarHostState.showSnackbar("Saved to Web Bookmarks") }
                            }) {
                                Icon(Icons.Default.BookmarkAdd, contentDescription = "Bookmark Link")
                            }
                        }
                        IconButton(onClick = {
                            if (onShareToExternalChannel != null) {
                                onShareToExternalChannel(currentUrl)
                            } else {
                                SocialBridge.shareTextEverywhere(context, currentUrl)
                            }
                        }) {
                            Icon(Icons.Default.Share, contentDescription = "Share Link")
                        }
                    }
                }
            }
        ) { innerPadding ->
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.setSupportZoom(true)
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                val uri = request?.url ?: return false
                                val scheme = uri.scheme?.lowercase() ?: ""
                                return if (scheme == "http" || scheme == "https") {
                                    false
                                } else {
                                    if (scheme == "tel" || scheme == "mailto" || scheme == "smsto") {
                                        try {
                                            ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            })
                                        } catch (_: Exception) {}
                                    }
                                    true
                                }
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                url?.let { currentUrl = it }
                                view?.title?.takeIf { it.isNotBlank() }?.let { pageTitle = it }
                                canGoBack = view?.canGoBack() == true
                                canGoForward = view?.canGoForward() == true
                            }
                        }

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress
                            }

                            override fun onReceivedTitle(view: WebView?, title: String?) {
                                if (!title.isNullOrBlank()) pageTitle = title
                            }
                        }

                        loadUrl(safeStartUrl)
                        webViewRef = this
                    }
                }
            )
        }
    }

    aiInsight?.let { insight ->
        AlertDialog(
            onDismissRequest = { aiInsight = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("AI Web Link Insight")
                }
            },
            text = { Text(insight, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                TextButton(onClick = { aiInsight = null }) { Text("Close") }
            }
        )
    }
}
