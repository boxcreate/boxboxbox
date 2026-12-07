package com.f1tracker.ui.redesign.shell

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.BoxHeader
import com.f1tracker.ui.design.components.BoxWordmark

/**
 * In-app reader for news articles: the BOX BOX BOX header with back and share buttons above a
 * WebView that blocks common ad hosts and hides site navigation once the page has loaded.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun ArticleWebView(
    url: String,
    onBack: () -> Unit,
    updateAvailable: Boolean,
    onUpdateClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = BoxTheme.colors
    val context = LocalContext.current
    var isLoading by remember(url) { mutableStateOf(true) }
    val pageBackground = colors.ground.toArgb()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.ground),
    ) {
        BoxHeader(
            modifier = Modifier
                .background(colors.ground)
                .statusBarsPadding(),
            updateAvailable = updateAvailable,
            onUpdateClick = onUpdateClick,
            onBack = onBack,
            onShare = {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, url)
                }
                context.startActivity(Intent.createChooser(send, null))
            },
            shareContentDescription = "Share article",
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .navigationBarsPadding(),
        ) {
            AndroidView(
                factory = { viewContext ->
                    WebView(viewContext).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.cacheMode = WebSettings.LOAD_DEFAULT
                        setBackgroundColor(pageBackground)
                        webViewClient = ArticleWebViewClient(
                            onLoadingChange = { loading -> isLoading = loading },
                        )
                        loadUrl(url)
                    }
                },
                onRelease = { view ->
                    view.stopLoading()
                    view.destroy()
                },
                modifier = Modifier.fillMaxSize(),
            )
            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(colors.ground)
                        .semantics { contentDescription = "Loading article" },
                    contentAlignment = Alignment.Center,
                ) {
                    BoxWordmark()
                }
            }
        }
    }
}

/** WebView client that reports loading state, blocks ad hosts and hides page chrome. */
private class ArticleWebViewClient(
    private val onLoadingChange: (Boolean) -> Unit,
) : WebViewClient() {

    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        onLoadingChange(true)
    }

    override fun onPageCommitVisible(view: WebView?, url: String?) {
        super.onPageCommitVisible(view, url)
        onLoadingChange(false)
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        super.onPageFinished(view, url)
        onLoadingChange(false)
        view?.evaluateJavascript(CleanupScript, null)
    }

    override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
        val requestUrl = request?.url?.toString()?.lowercase() ?: return null
        if (AdHosts.any { requestUrl.contains(it) }) {
            return WebResourceResponse("text/plain", "utf-8", null)
        }
        return super.shouldInterceptRequest(view, request)
    }

    private companion object {
        val AdHosts = listOf(
            "doubleclick.net", "googlesyndication.com", "google-analytics.com",
            "criteo.com", "outbrain.com", "taboola.com", "rubiconproject.com",
            "pubmatic.com", "openx.net", "adnxs.com", "smartadserver.com",
            "amazon-adsystem.com", "moatads.com", "ads.motorsport.com",
        )

        /** Hides advertising slots, site headers and recommendation widgets. */
        val CleanupScript = """
            (function() {
                function hide(selectors, collapse) {
                    selectors.forEach(function(selector) {
                        var nodes = document.querySelectorAll(selector);
                        for (var i = 0; i < nodes.length; i++) {
                            nodes[i].style.display = 'none';
                            if (collapse) {
                                nodes[i].style.visibility = 'hidden';
                                nodes[i].style.height = '0';
                            }
                        }
                    });
                }
                hide(['.ad', '.advertisement', '.banner-ad', '[id*="google_ads"]', '.adsbygoogle',
                      '[class*="ad-container"]', '[class*="ad_wrapper"]', '.ad-slot', '.ad-unit',
                      '.ms-ad', '.ms-ad-wrapper'], false);
                hide(['header', 'nav', '.header', '.site-header', '.main-header', '.nav', '.navbar',
                      '.navigation', '.main-nav', '.menu', '.top-bar', '.top-nav', '[role="banner"]',
                      '[role="navigation"]', '.f1-header', '.espn-header', '.ms-header', '.ms-navbar',
                      '.ms-navigation'], false);
                hide(['.ms-widget-recommended', '.ms-read-more', '.ms-related-articles', '.related-content',
                      '.video-player-overlay', '.vjs-overlay', '[class*="recommend"]', '[class*="suggestion"]',
                      '.dailymotion-widget', '.connatix-widget', '.ms-item--video', '.widget-video'], true);
                var divs = document.getElementsByTagName('div');
                for (var i = 0; i < divs.length; i++) {
                    var text = divs[i].textContent.trim().toLowerCase();
                    if (text === 'recommended for you' || text === 'videos' || text === 'related') {
                        divs[i].style.display = 'none';
                        var parent = divs[i].parentElement;
                        if (parent && parent.className.includes('widget')) {
                            parent.style.display = 'none';
                        }
                    }
                }
            })();
        """.trimIndent()
    }
}
