package com.junkfood.seal.ui.page.settings.network

import android.webkit.WebView as AndroidWebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.accompanist.web.AccompanistWebChromeClient
import com.google.accompanist.web.AccompanistWebViewClient
import com.google.accompanist.web.WebView
import com.google.accompanist.web.rememberWebViewState
import com.junkfood.seal.R
import com.junkfood.seal.database.objects.CookieProfile
import com.junkfood.seal.ui.component.ConfirmButton
import com.junkfood.seal.ui.component.OutlinedDismissButton
import com.junkfood.seal.ui.component.SealDialog
import com.junkfood.seal.util.COOKIES
import com.junkfood.seal.util.DatabaseUtil
import com.junkfood.seal.util.DownloadUtil
import com.junkfood.seal.util.FileUtil
import com.junkfood.seal.util.FileUtil.getCookiesFile
import com.junkfood.seal.util.PreferenceUtil.updateBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val HOME_URL = "https://www.youtube.com/"

/**
 * 内置浏览器页面：让用户登录视频平台（YouTube / B站 等），
 * 登录后点击"导出 Cookies"，将 WebView 中的 Cookies 导出为
 * yt-dlp 可用的 Netscape 格式，保存为 [CookieProfile]，供下载时启用 Cookies 选项使用。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CookieBrowserPage(
    onNavigateBack: () -> Unit = {},
    onCookiesExported: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var url by remember { mutableStateOf(HOME_URL) }
    var exportStatus by remember { mutableStateOf("") }
    var showExportDialog by remember { mutableStateOf(false) }

    var nativeWebView by remember { mutableStateOf<AndroidWebView?>(null) }
    val webViewState = rememberWebViewState(HOME_URL)

    fun loadWebUrl(input: String) {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return
        nativeWebView?.loadUrl(if (trimmed.startsWith("http")) trimmed else "https://$trimmed")
    }

    // 系统返回键优先在 WebView 内部后退，退无可退时才退出本页，避免用户被困在浏览器里
    BackHandler {
        val webView = nativeWebView
        if (webView != null && webView.canGoBack()) webView.goBack() else onNavigateBack()
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.cookie_browser)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.close),
                        )
                    }
                },
            )
        },
        bottomBar = {
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = exportStatus,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Button(onClick = { showExportDialog = true }) {
                    Text(stringResource(R.string.export_cookies))
                }
            }
        },
    ) { paddingValues ->
        Column(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
            // 地址栏：WebView 前进 / 后退 / 刷新 + 输入跳转
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { nativeWebView?.goBack() }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = null,
                    )
                }
                IconButton(onClick = { nativeWebView?.goForward() }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = null,
                    )
                }
                IconButton(onClick = { nativeWebView?.reload() }) {
                    Icon(imageVector = Icons.Outlined.Sync, contentDescription = null)
                }
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                    label = { Text(stringResource(R.string.video_url)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { loadWebUrl(url) }),
                    trailingIcon = {
                        IconButton(onClick = { loadWebUrl(url) }) {
                            Icon(imageVector = Icons.Outlined.Search, contentDescription = null)
                        }
                    },
                )
            }

            // WebView 内容区：必须使用 weight 才能给底部的导出按钮留出空间
            WebView(
                state = webViewState,
                client = AccompanistWebViewClient(),
                chromeClient = object : AccompanistWebChromeClient() {},
                modifier = Modifier.fillMaxWidth().weight(1f),
                factory = { webViewContext ->
                    AndroidWebView(webViewContext).apply {
                        nativeWebView = this
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                    }
                },
            )
        }
    }

    // 导出 Cookies 确认对话框
    if (showExportDialog) {
        SealDialog(
            onDismissRequest = { showExportDialog = false },
            title = { Text(stringResource(R.string.export_cookies)) },
            dismissButton = {
                OutlinedDismissButton(text = stringResource(R.string.cancel)) {
                    showExportDialog = false
                }
            },
            confirmButton = {
                ConfirmButton(
                    text = stringResource(R.string.export),
                ) {
                    scope.launch {
                        // WebView 只能在主线程读取，先拿到当前页面地址
                        val pageUrl = nativeWebView?.url ?: HOME_URL
                        val exported =
                            withContext(Dispatchers.IO) {
                                val cookiesContent =
                                    DownloadUtil.getCookiesContentFromDatabase().getOrNull()
                                if (cookiesContent.isNullOrEmpty()) {
                                    false
                                } else {
                                    // 写入 cookies 文件并启用 cookies 选项
                                    FileUtil.writeContentToFile(
                                        cookiesContent,
                                        context.getCookiesFile(),
                                    )
                                    COOKIES.updateBoolean(true)
                                    // 同一地址重复导出时更新旧记录，避免每次导出都新增一条重复条目
                                    val existingProfile =
                                        DatabaseUtil.getCookiesFlow()
                                            .first()
                                            .firstOrNull { it.url == pageUrl }
                                    if (existingProfile == null) {
                                        DatabaseUtil.insertCookieProfile(
                                            CookieProfile(
                                                id = 0,
                                                url = pageUrl,
                                                content = cookiesContent,
                                            )
                                        )
                                    } else {
                                        DatabaseUtil.updateCookieProfile(
                                            existingProfile.copy(content = cookiesContent)
                                        )
                                    }
                                    true
                                }
                            }
                        if (exported) {
                            exportStatus = "Cookies 已导出（$pageUrl）"
                            showExportDialog = false
                            onCookiesExported()
                        } else {
                            exportStatus = "未找到 Cookies，请先在页面中登录"
                        }
                    }
                }
            },
            text = {
                Text(
                    text = stringResource(R.string.export_cookies_desc),
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
        )
    }
}
