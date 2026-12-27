package com.ytmandroid.app.ui.screens

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ytmandroid.app.data.auth.AuthHelpers

private const val LOGIN_URL =
    "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fmusic.youtube.com%2F"

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun GoogleLoginDialog(
    isVerifying: Boolean,
    errorText: String?,
    onDismiss: () -> Unit,
    onCookieCaptured: (String) -> Unit
) {
    var pageLoading by remember { mutableStateOf(true) }
    var capturedOnce by remember { mutableStateOf(false) }
    val accent = MaterialTheme.colorScheme.primary

    fun tryExtractAndSend() {
        if (capturedOnce || isVerifying) return
        val cm = CookieManager.getInstance()
        cm.flush()
        val combined = collectYoutubeCookies(cm) ?: return
        if (hasSessionCookie(combined)) {
            capturedOnce = true
            onCookieCaptured(combined)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding(),
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close")
                        }
                        Text(
                            text = "Sign in with Google",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    TextButton(
                        enabled = !isVerifying,
                        onClick = {
                            capturedOnce = false
                            tryExtractAndSend()
                        }
                    ) {
                        Text(if (isVerifying) "Verifying..." else "Done")
                    }
                }

                if (pageLoading || isVerifying) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = accent
                    )
                }

                if (!errorText.isNullOrBlank()) {
                    Text(
                        text = errorText,
                        color = accent,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }

                AndroidView(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    factory = { context ->
                        WebView(context).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            val cm = CookieManager.getInstance()
                            cm.setAcceptCookie(true)
                            cm.setAcceptThirdPartyCookies(this, true)

                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.userAgentString = settings.userAgentString
                                .replace("; wv", "")
                                .replace("wv)", ")")

                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean = false

                                override fun onPageStarted(
                                    view: WebView?,
                                    url: String?,
                                    favicon: android.graphics.Bitmap?
                                ) {
                                    pageLoading = true
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    pageLoading = false
                                    if (url != null && url.startsWith("https://music.youtube.com")) {
                                        tryExtractAndSend()
                                    }
                                }
                            }
                            loadUrl(LOGIN_URL)
                        }
                    }
                )
            }
        }
    }
}

/**
 * Fallback browser-cookie sign-in matching upstream ytm-rs #723:
 * paste the Cookie header from music.youtube.com if the sign-in WebView doesn't work.
 */
@Composable
fun CookieLoginDialog(
    isVerifying: Boolean,
    errorText: String?,
    onDismiss: () -> Unit,
    onSubmitCookie: (String) -> Unit
) {
    var rawCookie by remember { mutableStateOf("") }
    val accent = MaterialTheme.colorScheme.primary
    val cleaned = AuthHelpers.normalizeCookieHeader(rawCookie)

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Sign in with cookies",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close")
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "If Google's sign-in window doesn't work, open youtube.com or music.youtube.com in a desktop browser, open Developer Tools → Network, copy any request's Cookie header (containing SAPISID), and paste it below.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(14.dp))
                OutlinedTextField(
                    value = rawCookie,
                    onValueChange = { rawCookie = it },
                    label = { Text("Browser Cookie header") },
                    placeholder = { Text("SAPISID=...; __Secure-3PAPISID=...") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
                if (isVerifying) {
                    Spacer(modifier = Modifier.height(10.dp))
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = accent
                    )
                }
                if (!errorText.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = errorText,
                        style = MaterialTheme.typography.bodySmall,
                        color = accent
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss, enabled = !isVerifying) {
                        Text("Cancel")
                    }
                    Button(
                        enabled = !isVerifying && cleaned.isNotEmpty(),
                        onClick = { onSubmitCookie(cleaned) },
                        colors = ButtonDefaults.buttonColors(containerColor = accent)
                    ) {
                        Text(if (isVerifying) "Verifying..." else "Sign in")
                    }
                }
            }
        }
    }
}

private fun collectYoutubeCookies(cm: CookieManager): String? {
    val map = LinkedHashMap<String, String>()
    for (url in listOf("https://www.youtube.com", "https://music.youtube.com")) {
        val raw = cm.getCookie(url) ?: continue
        for (part in raw.split(';')) {
            val trimmed = part.trim()
            val eq = trimmed.indexOf('=')
            if (eq > 0) {
                map[trimmed.substring(0, eq).trim()] = trimmed.substring(eq + 1).trim()
            }
        }
    }
    if (map.isEmpty()) return null
    return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
}

private fun hasSessionCookie(cookie: String): Boolean {
    return cookie.contains("SAPISID=") ||
        cookie.contains("__Secure-1PAPISID=") ||
        cookie.contains("__Secure-3PAPISID=")
}
