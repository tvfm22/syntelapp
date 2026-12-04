package com.example.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.R
import com.example.data.local.ConnectivityObserver
import com.example.notifications.NotificationPollWorker
import com.example.notifications.NotificationPrefs
import com.example.notifications.SyntelNotificationHelper
import com.example.ui.components.KukerBrandLogo
import com.example.ui.theme.LocalSyntelColors
import com.example.ui.theme.SyntelTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val PAGE_BG_HEX_INT: Int = 0xFFF4F6FB.toInt()
private val KukerSplashEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

private sealed interface JsDialogState {
    data class Alert(val message: String, val result: JsResult) : JsDialogState
    data class Confirm(val message: String, val result: JsResult) : JsDialogState
    data class Prompt(val message: String, val defaultValue: String, val result: JsPromptResult) : JsDialogState
}

/**
 * 1:1 Android WebView App synced directly with the latest Kuker/Syntel 5.14 PWA web project
 * (`BuildConfig.SYNTEL_BASE_URL`), matching `kuker_splash.html`, `icon.svg`, and `offline.html`,
 * preserving the website's mobile app bar, bottom navigation, swipe-to-close drawer, and design
 * system while providing bundled Vazir & Plus Jakarta Sans fallbacks and native Android notifications.
 */
@Composable
fun SyntelAppRoot(
    pendingNotificationUrl: String?,
    onConsumeNotificationUrl: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val connectivityObserver = remember(context) { ConnectivityObserver(context.applicationContext) }
    val isOnline by connectivityObserver.isOnline.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    val baseUrl = remember { BuildConfig.SYNTEL_BASE_URL.trimEnd('/') + "/" }
    val pwaStartUrl = remember { baseUrl + "?source=pwa" }
    val baseHost = remember { Uri.parse(baseUrl).host.orEmpty() }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    var isSidebarOpen by remember { mutableStateOf(false) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var hasLoadedFirstPage by remember { mutableStateOf(false) }
    var pageError by remember { mutableStateOf<String?>(null) }
    var jsDialog by remember { mutableStateOf<JsDialogState?>(null) }
    var fileUploadCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

    // Runtime notification permission on Android 13+ (API 33+)
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            SyntelNotificationHelper.ensureChannel(context)
            NotificationPollWorker.schedulePeriodicPolling(context)
            scope.launch { SyntelNotificationHelper.pollAndNotify(context) }
        }
    }

    // Zero-permission system file picker (Google Play compliant) for web <input type="file">
    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        fileUploadCallback?.onReceiveValue(uris.toTypedArray())
        fileUploadCallback = null
    }

    // Initialize notification channel, permission request, and WorkManager periodic polling
    LaunchedEffect(Unit) {
        SyntelNotificationHelper.ensureChannel(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !SyntelNotificationHelper.canPostNotifications(context)
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            NotificationPollWorker.schedulePeriodicPolling(context)
        }
    }

    // Real-time foreground notification polling every 25 seconds while app is open
    LaunchedEffect(isOnline) {
        if (!isOnline) return@LaunchedEffect
        while (isActive) {
            SyntelNotificationHelper.pollAndNotify(context)
            delay(25_000L)
        }
    }

    // Deep-link navigation when user taps a native Android notification
    LaunchedEffect(pendingNotificationUrl, webViewRef) {
        val target = pendingNotificationUrl
        val wv = webViewRef
        if (!target.isNullOrBlank() && wv != null) {
            pageError = null
            isSidebarOpen = false
            wv.loadUrl(target)
            onConsumeNotificationUrl()
        }
    }

    // Auto-reload when connectivity returns after an offline error
    LaunchedEffect(isOnline) {
        val wv = webViewRef ?: return@LaunchedEffect
        wv.settings.cacheMode = if (isOnline) {
            WebSettings.LOAD_DEFAULT
        } else {
            WebSettings.LOAD_CACHE_ELSE_NETWORK
        }
        if (isOnline && pageError != null) {
            pageError = null
            wv.reload()
        }
    }

    // Handle system Back button: close website drawer first, then WebView history
    BackHandler(enabled = isSidebarOpen || canGoBack) {
        if (isSidebarOpen) {
            webViewRef?.evaluateJavascript(
                "(function(){ if (typeof setSidebarState === 'function') { setSidebarState(false, false); } else if (typeof toggleSidebar === 'function') { var s = document.getElementById('sidebar'); if (s && s.classList.contains('open')) toggleSidebar(); } })();",
                null,
            )
            isSidebarOpen = false
        } else {
            webViewRef?.goBack()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { CookieManager.getInstance().flush() }
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    SyntelTheme {
        val cs = MaterialTheme.colorScheme
        val sem = LocalSyntelColors.current

        Scaffold(
            containerColor = cs.background,
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                ) { data ->
                    Snackbar(
                        shape = RoundedCornerShape(14.dp),
                        containerColor = Color(0xFF0F172A),
                        contentColor = Color.White,
                    ) {
                        Text(
                            text = data.visuals.message,
                            textAlign = TextAlign.Center,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            },
        ) { _ ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(cs.background)
                    .safeDrawingPadding()
                    .imePadding(),
            ) {
                AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("syntel_webview"),
                    factory = { ctx ->
                        createSyntelWebView(
                            context = ctx,
                            baseUrl = baseUrl,
                            baseHost = baseHost,
                            isOnline = isOnline,
                            onProgressChanged = { p -> loadProgress = p },
                            onNavigationStateChanged = { back -> canGoBack = back },
                            onSidebarStateChanged = { open -> isSidebarOpen = open },
                            onPageReady = { url ->
                                hasLoadedFirstPage = true
                                pageError = null
                                isSidebarOpen = false
                                runCatching { CookieManager.getInstance().flush() }
                                scope.launch {
                                    if (NotificationPrefs.isAuthResetUrl(url, baseHost)) {
                                        NotificationPrefs.clearSession(ctx.applicationContext)
                                    } else {
                                        val cafe = NotificationPrefs.extractCafeCodeFromUrl(url, baseHost)
                                        if (!cafe.isNullOrBlank()) {
                                            NotificationPrefs.setActiveCafe(ctx.applicationContext, cafe)
                                            SyntelNotificationHelper.pollAndNotify(ctx.applicationContext)
                                        }
                                    }
                                }
                            },
                            onMainFrameError = { msg ->
                                hasLoadedFirstPage = true
                                pageError = msg
                            },
                            onJsDialog = { dialog -> jsDialog = dialog },
                            onShowFileChooser = { callback, mimeTypes ->
                                fileUploadCallback?.onReceiveValue(null)
                                fileUploadCallback = callback
                                val mimes = mimeTypes.ifEmpty { arrayOf("*/*") }
                                fileChooserLauncher.launch(mimes)
                            },
                            onDownloadStarted = { fileName ->
                                scope.launch {
                                    snackbarHostState.showSnackbar("در حال دانلود «$fileName»...")
                                }
                            },
                        ).also { wv ->
                            webViewRef = wv
                            val initialUrl = pendingNotificationUrl?.takeIf { it.isNotBlank() } ?: pwaStartUrl
                            if (!pendingNotificationUrl.isNullOrBlank()) {
                                onConsumeNotificationUrl()
                            }
                            wv.loadUrl(initialUrl)
                        }
                    },
                )

                // Slim top progress indicator while navigating between pages
                if (hasLoadedFirstPage && loadProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { loadProgress / 100f },
                        color = Color(0xFF7C3AED),
                        trackColor = Color.Transparent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                            .align(Alignment.TopCenter),
                    )
                }

                // Exact 1:1 native replica of 5.14 `includes/kuker_splash.html`
                AnimatedVisibility(
                    visible = !hasLoadedFirstPage && pageError == null,
                    exit = fadeOut(animationSpec = tween(durationMillis = 220, easing = KukerSplashEasing)),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    KukerPwaLoadingScreen()
                }

                // Clean offline / connection error fallback (synced 1:1 with 5.14 `offline.html`)
                if (pageError != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(cs.background)
                            .padding(20.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 400.dp),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = cs.surface),
                            border = BorderStroke(1.dp, sem.cardBorder),
                            elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                KukerBrandLogo(iconSize = 30.dp, fontSizeSp = 24f, spacing = 8.dp)
                                Spacer(Modifier.height(4.dp))
                                Box(
                                    modifier = Modifier
                                        .size(76.dp)
                                        .clip(RoundedCornerShape(22.dp))
                                        .background(cs.primary.copy(alpha = 0.10f))
                                        .border(
                                            width = 1.dp,
                                            color = cs.primary.copy(alpha = 0.22f),
                                            shape = RoundedCornerShape(22.dp),
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.CloudOff,
                                        contentDescription = stringResource(R.string.cd_offline_banner),
                                        tint = cs.primary,
                                        modifier = Modifier.size(36.dp),
                                    )
                                }
                                Text(
                                    text = if (!isOnline) "اتصال اینترنت برقرار نیست" else "خطا در ارتباط با سرور",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = cs.onSurface,
                                    fontWeight = FontWeight.ExtraBold,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = if (!isOnline) {
                                        "دسترسی به شبکه در دسترس نیست. لطفاً اتصال وای‌فای یا اینترنت همراه خود را بررسی کرده و دوباره تلاش کنید."
                                    } else {
                                        "امکان بارگذاری صفحه از سرور وجود نداشت. لطفاً مجدداً تلاش کنید."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(Modifier.height(6.dp))
                                Button(
                                    onClick = {
                                        pageError = null
                                        webViewRef?.reload()
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("offline_retry_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Refresh,
                                        contentDescription = stringResource(R.string.cd_refresh),
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text("تلاش مجدد", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Native Persian Material 3 dialogs (centered) for JavaScript alert/confirm/prompt
        jsDialog?.let { dialog ->
            when (dialog) {
                is JsDialogState.Alert -> {
                    AlertDialog(
                        onDismissRequest = {
                            dialog.result.confirm()
                            jsDialog = null
                        },
                        containerColor = cs.surface,
                        shape = RoundedCornerShape(18.dp),
                        text = {
                            Text(
                                text = dialog.message,
                                textAlign = TextAlign.Center,
                                color = cs.onSurface,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    dialog.result.confirm()
                                    jsDialog = null
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED)),
                            ) {
                                Text("تایید", fontWeight = FontWeight.Bold)
                            }
                        },
                    )
                }

                is JsDialogState.Confirm -> {
                    AlertDialog(
                        onDismissRequest = {
                            dialog.result.cancel()
                            jsDialog = null
                        },
                        containerColor = cs.surface,
                        shape = RoundedCornerShape(18.dp),
                        text = {
                            Text(
                                text = dialog.message,
                                textAlign = TextAlign.Center,
                                color = cs.onSurface,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    dialog.result.confirm()
                                    jsDialog = null
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED)),
                            ) {
                                Text("تایید", fontWeight = FontWeight.Bold)
                            }
                        },
                        dismissButton = {
                            TextButton(
                                onClick = {
                                    dialog.result.cancel()
                                    jsDialog = null
                                },
                            ) {
                                Text("انصراف", color = cs.onSurfaceVariant)
                            }
                        },
                    )
                }

                is JsDialogState.Prompt -> {
                    var promptInput by remember(dialog) { mutableStateOf(dialog.defaultValue) }
                    AlertDialog(
                        onDismissRequest = {
                            dialog.result.cancel()
                            jsDialog = null
                        },
                        containerColor = cs.surface,
                        shape = RoundedCornerShape(18.dp),
                        text = {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = dialog.message,
                                    textAlign = TextAlign.Center,
                                    color = cs.onSurface,
                                )
                                OutlinedTextField(
                                    value = promptInput,
                                    onValueChange = { promptInput = it },
                                    singleLine = true,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    dialog.result.confirm(promptInput)
                                    jsDialog = null
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED)),
                            ) {
                                Text("تایید", fontWeight = FontWeight.Bold)
                            }
                        },
                        dismissButton = {
                            TextButton(
                                onClick = {
                                    dialog.result.cancel()
                                    jsDialog = null
                                },
                            ) {
                                Text("انصراف", color = cs.onSurfaceVariant)
                            }
                        },
                    )
                }
            }
        }
    }
}

/**
 * Exact 1:1 Jetpack Compose implementation of the 5.14 web loading screen (`kuker_splash.html`):
 * - `#F4F6FB` surface background
 * - 42dp architectural K mark (#0F172A + #7C3AED) + Plus Jakarta Sans ExtraBold "Kuker" wordmark
 * - 112dp × 3dp pill progress track (`#E2E8F0`) with sliding 48% `#7C3AED` bar (900ms cubic-bezier)
 */
@Composable
private fun KukerPwaLoadingScreen() {
    val barWidthDp = 112.dp
    val indicatorWidthDp = 54.dp // ~48% of 112dp
    val indicatorWidthPx = with(LocalDensity.current) { indicatorWidthDp.toPx() }

    val transition = rememberInfiniteTransition(label = "kuker_splash_slide")
    val slideFraction by transition.animateFloat(
        initialValue = -1.10f,
        targetValue = 2.30f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = KukerSplashEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "splash_bar_offset",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF4F6FB))
            .testTag("pwa_loading_screen"),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            KukerBrandLogo(
                iconSize = 42.dp,
                fontSizeSp = 32f,
                spacing = 10.dp,
            )

            Box(
                modifier = Modifier
                    .width(barWidthDp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color(0xFFE2E8F0)),
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    modifier = Modifier
                        .width(indicatorWidthDp)
                        .fillMaxHeight()
                        .graphicsLayer {
                            translationX = slideFraction * indicatorWidthPx
                        }
                        .clip(RoundedCornerShape(99.dp))
                        .background(Color(0xFF7C3AED)),
                )
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createSyntelWebView(
    context: Context,
    baseUrl: String,
    baseHost: String,
    isOnline: Boolean,
    onProgressChanged: (Int) -> Unit,
    onNavigationStateChanged: (Boolean) -> Unit,
    onSidebarStateChanged: (Boolean) -> Unit,
    onPageReady: (String) -> Unit,
    onMainFrameError: (String) -> Unit,
    onJsDialog: (JsDialogState) -> Unit,
    onShowFileChooser: (ValueCallback<Array<Uri>>, Array<String>) -> Unit,
    onDownloadStarted: (String) -> Unit,
): WebView {
    val webView = WebView(context).apply {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        setBackgroundColor(PAGE_BG_HEX_INT)
        overScrollMode = View.OVER_SCROLL_NEVER
    }

    val cookieManager = CookieManager.getInstance()
    cookieManager.setAcceptCookie(true)
    cookieManager.setAcceptThirdPartyCookies(webView, true)

    webView.settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        databaseEnabled = true
        loadsImagesAutomatically = true
        useWideViewPort = true
        loadWithOverviewMode = true
        textZoom = 100
        builtInZoomControls = false
        displayZoomControls = false
        setSupportZoom(false)
        allowFileAccess = false
        allowContentAccess = true
        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        cacheMode = if (isOnline) WebSettings.LOAD_DEFAULT else WebSettings.LOAD_CACHE_ELSE_NETWORK
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            isAlgorithmicDarkeningAllowed = false
        }
    }

    // Native JS bridge for notifications + syncing website sidebar drawer with Android Back button
    webView.addJavascriptInterface(
        SyntelJsBridge(
            appContext = context.applicationContext,
            baseUrl = baseUrl,
            onSidebarStateChanged = onSidebarStateChanged,
        ),
        "SyntelAndroid",
    )

    // Authenticated PDF/Excel downloads via Android DownloadManager
    webView.setDownloadListener(
        DownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            runCatching {
                val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
                val req = DownloadManager.Request(Uri.parse(url)).apply {
                    setMimeType(mimeType)
                    val cookies = CookieManager.getInstance().getCookie(url)
                    if (!cookies.isNullOrBlank()) addRequestHeader("Cookie", cookies)
                    if (!userAgent.isNullOrBlank()) addRequestHeader("User-Agent", userAgent)
                    setTitle(fileName)
                    setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                }
                val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                dm.enqueue(req)
                onDownloadStarted(fileName)
            }
        },
    )

    webView.webChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView?, newProgress: Int) {
            onProgressChanged(newProgress)
        }

        override fun onJsAlert(
            view: WebView?,
            url: String?,
            message: String?,
            result: JsResult?,
        ): Boolean {
            if (result != null) {
                onJsDialog(JsDialogState.Alert(message.orEmpty(), result))
                return true
            }
            return super.onJsAlert(view, url, message, result)
        }

        override fun onJsConfirm(
            view: WebView?,
            url: String?,
            message: String?,
            result: JsResult?,
        ): Boolean {
            if (result != null) {
                onJsDialog(JsDialogState.Confirm(message.orEmpty(), result))
                return true
            }
            return super.onJsConfirm(view, url, message, result)
        }

        override fun onJsPrompt(
            view: WebView?,
            url: String?,
            message: String?,
            defaultValue: String?,
            result: JsPromptResult?,
        ): Boolean {
            if (result != null) {
                onJsDialog(JsDialogState.Prompt(message.orEmpty(), defaultValue.orEmpty(), result))
                return true
            }
            return super.onJsPrompt(view, url, message, defaultValue, result)
        }

        override fun onShowFileChooser(
            webView: WebView?,
            filePathCallback: ValueCallback<Array<Uri>>?,
            fileChooserParams: FileChooserParams?,
        ): Boolean {
            if (filePathCallback == null) return false
            val acceptTypes = fileChooserParams?.acceptTypes
                ?.filter { it.isNotBlank() }
                ?.toTypedArray()
                ?: emptyArray()
            onShowFileChooser(filePathCallback, acceptTypes)
            return true
        }
    }

    webView.webViewClient = object : WebViewClient() {

        override fun shouldInterceptRequest(
            view: WebView?,
            request: WebResourceRequest?,
        ): WebResourceResponse? {
            val uri = request?.url
            if (uri != null && uri.host.equals(baseHost, ignoreCase = true)) {
                val fontResId = when (uri.path) {
                    "/__app_assets__/vazirmatn.ttf" -> R.font.vazirmatn
                    "/__app_assets__/plus_jakarta_sans.ttf" -> R.font.plus_jakarta_sans
                    else -> null
                }
                if (fontResId != null) {
                    return runCatching {
                        val stream = context.resources.openRawResource(fontResId)
                        WebResourceResponse(
                            "font/ttf",
                            null,
                            200,
                            "OK",
                            mapOf(
                                "Access-Control-Allow-Origin" to "*",
                                "Cache-Control" to "public, max-age=31536000",
                            ),
                            stream,
                        )
                    }.getOrNull()
                }
            }
            return super.shouldInterceptRequest(view, request)
        }

        override fun shouldOverrideUrlLoading(
            view: WebView?,
            request: WebResourceRequest?,
        ): Boolean {
            val uri = request?.url ?: return false
            val scheme = uri.scheme?.lowercase().orEmpty()
            if (scheme == "http" || scheme == "https") {
                if (uri.host.equals(baseHost, ignoreCase = true)) {
                    return false
                }
            }
            runCatching {
                val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
            return true
        }

        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
            onNavigationStateChanged(view?.canGoBack() == true)
            onSidebarStateChanged(false)
        }

        override fun onPageCommitVisible(view: WebView?, url: String?) {
            view?.evaluateJavascript(SYNTEL_ANDROID_BRIDGE_JS, null)
        }

        override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
            onNavigationStateChanged(view?.canGoBack() == true)
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            onNavigationStateChanged(view?.canGoBack() == true)
            view?.evaluateJavascript(SYNTEL_ANDROID_BRIDGE_JS, null)
            if (!url.isNullOrBlank()) {
                onPageReady(url)
            }
        }

        override fun onReceivedError(
            view: WebView?,
            request: WebResourceRequest?,
            error: WebResourceError?,
        ) {
            if (request?.isForMainFrame == true) {
                onMainFrameError(error?.description?.toString().orEmpty())
            }
        }
    }

    return webView
}

private class SyntelJsBridge(
    private val appContext: Context,
    private val baseUrl: String,
    private val onSidebarStateChanged: (Boolean) -> Unit,
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun showNotification(title: String, message: String, url: String = "") {
        val target = url.ifBlank { baseUrl }
        SyntelNotificationHelper.showNotification(
            context = appContext,
            title = title,
            message = message,
            targetUrl = target,
        )
    }

    @JavascriptInterface
    fun setSidebarOpen(open: Boolean) {
        mainHandler.post { onSidebarStateChanged(open) }
    }
}

/**
 * Minimal, non-destructive Android WebView bridge synced 100% with Kuker 5.14:
 * 1. Bundled Vazir & Plus Jakarta Sans font fallbacks without altering site layout or icons.
 * 2. Keeps `color-scheme: light` so Android dark mode never distorts the site palette.
 * 3. Hides browser-only PWA install banners and suppresses duplicate HTML `#kukerSplash`
 *    (already rendered seamlessly by our native Android loading screen).
 * 4. Observes `#sidebar` drawer state via MutationObserver so Android Back closes it cleanly.
 */
private const val SYNTEL_ANDROID_BRIDGE_JS = """
(function() {
  try { sessionStorage.setItem('kuker_booted', '1'); } catch (e) {}

  var STYLE_ID = 'syntel-android-bridge-style';
  var css = [
    "@font-face {",
    "  font-family: 'VazirApp';",
    "  src: url('/__app_assets__/vazirmatn.ttf') format('truetype');",
    "  font-weight: 100 900;",
    "  font-style: normal;",
    "  font-display: swap;",
    "}",
    "@font-face {",
    "  font-family: 'PlusJakartaApp';",
    "  src: url('/__app_assets__/plus_jakarta_sans.ttf') format('truetype');",
    "  font-weight: 700 800;",
    "  font-style: normal;",
    "  font-display: swap;",
    "}",
    ":root, html, body {",
    "  color-scheme: light !important;",
    "}",
    "body, button, input, select, textarea {",
    "  font-family: 'Vazir', 'VazirApp', -apple-system, BlinkMacSystemFont, sans-serif;",
    "}",
    ".logo-wordmark, .sidebar-brand-wordmark, .offline-brand-name, .kuker-splash-wordmark {",
    "  font-family: 'Plus Jakarta Sans', 'PlusJakartaApp', -apple-system, BlinkMacSystemFont, sans-serif;",
    "}",
    /* Hide browser-only PWA install prompts & avoid double splash inside native Android app */
    ".mobile-pwa-install-wrap, [data-pwa-install-btn], #kuker-pwa-install-toast, #kuker-ios-install-modal, #kukerSplash {",
    "  display: none !important;",
    "}"
  ].join("\n");

  var existing = document.getElementById(STYLE_ID);
  if (existing) {
    existing.textContent = css;
  } else {
    var style = document.createElement('style');
    style.id = STYLE_ID;
    style.textContent = css;
    (document.head || document.documentElement).appendChild(style);
  }

  var webSplash = document.getElementById('kukerSplash');
  if (webSplash && webSplash.parentNode) {
    webSplash.parentNode.removeChild(webSplash);
  }

  /* Observe the website's own #sidebar open/close class for Android hardware Back support */
  var sidebar = document.getElementById('sidebar');
  if (sidebar && !sidebar.dataset.syntelBackObserved) {
    sidebar.dataset.syntelBackObserved = '1';
    var notify = function() {
      try {
        if (window.SyntelAndroid && window.SyntelAndroid.setSidebarOpen) {
          window.SyntelAndroid.setSidebarOpen(sidebar.classList.contains('open'));
        }
      } catch (e) {}
    };
    notify();
    if (typeof MutationObserver !== 'undefined') {
      new MutationObserver(notify).observe(sidebar, { attributes: true, attributeFilter: ['class'] });
    }
  }
})();
"""
