package com.kindhour.dongji

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.webkit.WebViewAssetLoader
import java.io.File
import java.io.FileOutputStream

/**
 * Thin WebView shell around assets/index.html (동지 0.1.8).
 * The HTML file is used exactly as provided; nothing in it is modified.
 *
 * - Served via WebViewAssetLoader from
 *   https://appassets.androidplatform.net/assets/index.html so that
 *   localStorage gets a stable secure origin and persists.
 * - JSON backup import works through WebChromeClient.onShowFileChooser.
 * - JSON backup export (a blob: download in the HTML) is intercepted by a
 *   small injected click handler and saved through the AndroidDownload
 *   JavaScript bridge, because WebView cannot download blob: URLs itself.
 */
class MainActivity : Activity() {

    private lateinit var webView: WebView
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var lastBackPressedAt = 0L

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        webView = WebView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true // localStorage
                @Suppress("DEPRECATION")
                databaseEnabled = true
                allowFileAccess = true
                allowContentAccess = true
                mediaPlaybackRequiresUserGesture = false
                setSupportZoom(false)
                builtInZoomControls = false
                displayZoomControls = false
                cacheMode = WebSettings.LOAD_DEFAULT
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            }
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView,
                    request: WebResourceRequest
                ): WebResourceResponse? = assetLoader.shouldInterceptRequest(request.url)

                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: WebResourceRequest
                ): Boolean {
                    val url = request.url
                    if (url.host == "appassets.androidplatform.net") return false
                    // External links (http/https/tel/mailto...) go to the browser
                    // or the matching app; the app itself stays offline.
                    return try {
                        startActivity(Intent(Intent.ACTION_VIEW, url))
                        true
                    } catch (e: Exception) {
                        true
                    }
                }

                override fun onPageFinished(view: WebView, url: String) {
                    super.onPageFinished(view, url)
                    if (url.startsWith("https://appassets.androidplatform.net/")) {
                        view.evaluateJavascript(DOWNLOAD_HOOK_JS, null)
                    }
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onShowFileChooser(
                    view: WebView,
                    callback: ValueCallback<Array<Uri>>,
                    params: FileChooserParams
                ): Boolean {
                    // JSON backup import (<input type="file" accept=".json,...">).
                    filePathCallback?.onReceiveValue(null)
                    filePathCallback = callback
                    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "*/*"
                        putExtra(
                            Intent.EXTRA_MIME_TYPES,
                            arrayOf("application/json", "text/plain", "*/*")
                        )
                    }
                    return try {
                        @Suppress("DEPRECATION")
                        startActivityForResult(intent, REQUEST_FILE_CHOOSER)
                        true
                    } catch (e: Exception) {
                        filePathCallback = null
                        false
                    }
                }
            }
            addJavascriptInterface(DownloadBridge(), "AndroidDownload")
            setDownloadListener { url, _, _, _, _ ->
                // Non-blob downloads (e.g. an external file link): hand to browser.
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    } catch (e: Exception) {
                        // No browser available; ignore.
                    }
                }
            }
        }
        setContentView(webView)

        if (savedInstanceState == null) {
            webView.loadUrl("https://appassets.androidplatform.net/assets/index.html")
        } else {
            webView.restoreState(savedInstanceState)
        }

        requestNotificationPermissionIfNeeded()
        NotificationScheduler.scheduleAll(this)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                REQUEST_NOTIFICATIONS
            )
        }
    }

    @Deprecated("Legacy result API kept for the WebView file chooser")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_FILE_CHOOSER) {
            val result = if (resultCode == RESULT_OK) {
                WebChromeClient.FileChooserParams.parseResult(resultCode, data)
            } else {
                null
            }
            filePathCallback?.onReceiveValue(result)
            filePathCallback = null
        }
    }

    @Deprecated("Back handling is intentionally explicit for double-press exit")
    override fun onBackPressed() {
        if (webView.canGoBack()) {
            webView.goBack()
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastBackPressedAt <= 2_000L) {
            finish()
        } else {
            lastBackPressedAt = now
            Toast.makeText(this, "한 번 더 누르면 종료돼요", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    override fun onDestroy() {
        filePathCallback?.onReceiveValue(null)
        filePathCallback = null
        webView.destroy()
        super.onDestroy()
    }

    /** Receives blob: downloads (JSON backup export) from the page. */
    inner class DownloadBridge {
        @JavascriptInterface
        fun saveFile(fileName: String, mimeType: String, base64Data: String) {
            try {
                val bytes = Base64.decode(base64Data, Base64.DEFAULT)
                val safeName = fileName.replace(Regex("[\\\\/:*?\"<>|]"), "_")
                    .ifBlank { "dongji-backup.json" }
                saveToDownloads(safeName, mimeType.ifBlank { "application/json" }, bytes)
                runOnUiThread {
                    Toast.makeText(
                        this@MainActivity,
                        "다운로드 폴더에 저장했어요: $safeName",
                        Toast.LENGTH_LONG
                    ).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(
                        this@MainActivity,
                        "파일 저장에 실패했어요",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun saveToDownloads(fileName: String, mimeType: String, bytes: ByteArray) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("MediaStore insert failed")
            contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                ?: throw IllegalStateException("MediaStore stream failed")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            contentResolver.update(uri, values, null, null)
        } else {
            val dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                ?: filesDir
            FileOutputStream(File(dir, fileName)).use { it.write(bytes) }
        }
    }

    companion object {
        private const val REQUEST_FILE_CHOOSER = 1001
        private const val REQUEST_NOTIFICATIONS = 2001

        // Intercepts <a download> clicks pointing at blob:/data: URLs
        // (the HTML's JSON backup export) and forwards the bytes to the
        // AndroidDownload bridge. The HTML file itself is not modified.
        private const val DOWNLOAD_HOOK_JS = """
            (function() {
              if (window.__dongjiDownloadHook) return;
              window.__dongjiDownloadHook = true;
              document.addEventListener('click', function(e) {
                var a = e.target && e.target.closest ? e.target.closest('a[download]') : null;
                if (!a) return;
                var href = a.href || '';
                if (href.indexOf('blob:') !== 0 && href.indexOf('data:') !== 0) return;
                e.preventDefault();
                fetch(href).then(function(r) { return r.blob(); }).then(function(b) {
                  var reader = new FileReader();
                  reader.onload = function() {
                    var s = String(reader.result);
                    var base64 = s.substring(s.indexOf(',') + 1);
                    window.AndroidDownload.saveFile(
                      a.download || 'dongji-backup.json',
                      b.type || 'application/json',
                      base64
                    );
                  };
                  reader.readAsDataURL(b);
                }).catch(function() {});
              }, true);
            })();
        """
    }
}
