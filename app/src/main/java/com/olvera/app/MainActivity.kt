package com.olvera.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.ByteArrayInputStream
import java.net.URLEncoder

data class QuickShortcut(
    val title: String,
    val url: String
)

object BrowserEngine {
    private val blockedDomains = setOf(
        "doubleclick.net",
        "googlesyndication.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "ads.yahoo.com",
        "taboola.com",
        "outbrain.com"
    )

    fun normalizeInput(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "https://duckduckgo.com"
        if (trimmed.startsWith("https://")) return trimmed
        if (trimmed.startsWith("http://")) return trimmed.replaceFirst("http://", "https://")
        val looksLikeDomain = !trimmed.contains(" ") && trimmed.contains(".")
        return if (looksLikeDomain) {
            "https://$trimmed"
        } else {
            "https://duckduckgo.com/?q=${URLEncoder.encode(trimmed, "UTF-8")}"
        }
    }

    fun isBlockedUrl(url: String): Boolean {
        val lower = url.lowercase()
        return blockedDomains.any { domain -> lower.contains(domain) }
    }

    fun emptyBlockedResponse(): WebResourceResponse {
        return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
    }
}

class MainActivity : Activity() {

    private lateinit var webView: WebView
    private lateinit var urlInput: EditText
    private lateinit var progressBar: ProgressBar
    private lateinit var homePanel: ScrollView
    private lateinit var shortcutsGrid: GridLayout
    private lateinit var rootLayout: LinearLayout
    private lateinit var topBar: LinearLayout
    private lateinit var bottomBar: LinearLayout

    private var accentColor: Int = Color.parseColor("#8B5CF6")
    private var isCyberCyan: Boolean = false
    private val shortcuts = mutableListOf<QuickShortcut>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("olvera_browser_prefs", Context.MODE_PRIVATE)
        isCyberCyan = prefs.getBoolean("cyber_cyan", false)
        accentColor = if (isCyberCyan) Color.parseColor("#06B6D4") else Color.parseColor("#8B5CF6")

        loadShortcuts(prefs)
        buildUi()
        setupWebView()
        renderShortcuts()
        showHomePanel()
    }

    private fun loadShortcuts(prefs: SharedPreferences) {
        shortcuts.clear()
        val saved = prefs.getString("shortcuts_v1", null)
        if (saved.isNullOrBlank()) {
            shortcuts.addAll(
                listOf(
                    QuickShortcut("DuckDuckGo", "https://duckduckgo.com"),
                    QuickShortcut("GitHub", "https://github.com"),
                    QuickShortcut("Wikipedia", "https://ar.wikipedia.org"),
                    QuickShortcut("YouTube", "https://m.youtube.com")
                )
            )
            saveShortcuts()
        } else {
            saved.split("||").forEach { entry ->
                val parts = entry.split("::")
                if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                    shortcuts.add(QuickShortcut(parts[0], parts[1]))
                }
            }
        }
    }

    private fun saveShortcuts() {
        val serialized = shortcuts.joinToString("||") { "${it.title}::${it.url}" }
        getSharedPreferences("olvera_browser_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString("shortcuts_v1", serialized)
            .apply()
    }

    private fun buildUi() {
        val bgDark = Color.parseColor("#09090B")
        val surfaceDark = Color.parseColor("#14141A")
        val textPrimary = Color.parseColor("#F4F4F5")

        rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgDark)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        }

        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(surfaceDark)
            setPadding(16, 14, 16, 14)
        }

        val homeBtn = createPillButton("🏠", surfaceDark, textPrimary) {
            showHomePanel()
        }

        urlInput = EditText(this).apply {
            hint = "ابحث أو اكتب رابطاً (HTTPS)..."
            setHintTextColor(Color.parseColor("#71717A"))
            setTextColor(textPrimary)
            textSize = 14f
            setSingleLine(true)
            maxLines = 1
            imeOptions = EditorInfo.IME_ACTION_GO
            setPadding(24, 14, 24, 14)
            background = GradientDrawable().apply {
                setColor(bgDark)
                cornerRadius = 28f
                setStroke(2, accentColor)
            }
            setOnEditorActionListener { _, actionId, event ->
                if (actionId == EditorInfo.IME_ACTION_GO ||
                    (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
                ) {
                    navigateTo(text.toString())
                    true
                } else {
                    false
                }
            }
        }

        val goBtn = createPillButton("اذهب", accentColor, Color.WHITE) {
            navigateTo(urlInput.text.toString())
        }

        topBar.addView(homeBtn)
        topBar.addView(
            urlInput,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = 10
                marginEnd = 10
            }
        )
        topBar.addView(goBtn)

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 6)
            progressTintList = ColorStateList.valueOf(accentColor)
            setBackgroundColor(bgDark)
            visibility = View.GONE
        }

        homePanel = ScrollView(this).apply {
            setBackgroundColor(bgDark)
            setPadding(20, 20, 20, 20)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        val homeContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val titleView = TextView(this).apply {
            text = "OLVERA • متصفح خاص وسريع"
            setTextColor(textPrimary)
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
        }

        val themeBtn = createPillButton("ثيم", surfaceDark, textPrimary) {
            toggleAccentTheme()
        }

        headerRow.addView(
            titleView,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        headerRow.addView(themeBtn)

        val shieldBanner = TextView(this).apply {
            text = "🛡️ حماية أساسية مفعّلة • حجب نطاقات إعلانية معروفة • فرض HTTPS"
            setTextColor(Color.parseColor("#A1A1AA"))
            textSize = 12.5f
            setPadding(18, 14, 18, 14)
            background = GradientDrawable().apply {
                setColor(surfaceDark)
                cornerRadius = 20f
                setStroke(1, Color.parseColor("#27272A"))
            }
        }

        val sectionLabel = TextView(this).apply {
            text = "اختصارات سريعة"
            setTextColor(accentColor)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(4, 18, 4, 10)
        }

        shortcutsGrid = GridLayout(this).apply {
            columnCount = 2
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val addShortcutBtn = createPillButton("+ إضافة اختصار", surfaceDark, textPrimary) {
            showAddShortcutDialog()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = 16
            }
        }

        homeContent.addView(headerRow)
        homeContent.addView(
            shieldBanner,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = 14
            }
        )
        homeContent.addView(sectionLabel)
        homeContent.addView(shortcutsGrid)
        homeContent.addView(addShortcutBtn)
        homePanel.addView(homeContent)

        webView = WebView(this).apply {
            setBackgroundColor(bgDark)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            visibility = View.GONE
        }

        bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(surfaceDark)
            setPadding(12, 10, 12, 10)
        }

        val backBtn = createPillButton("رجوع", surfaceDark, textPrimary) {
            if (webView.visibility == View.VISIBLE && webView.canGoBack()) {
                webView.goBack()
            } else {
                showHomePanel()
            }
        }
        val forwardBtn = createPillButton("تقديم", surfaceDark, textPrimary) {
            if (webView.visibility == View.VISIBLE && webView.canGoForward()) {
                webView.goForward()
            }
        }
        val reloadBtn = createPillButton("تحديث", surfaceDark, textPrimary) {
            if (webView.visibility == View.VISIBLE) {
                webView.reload()
            }
        }

        bottomBar.addView(backBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 8 })
        bottomBar.addView(forwardBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 8 })
        bottomBar.addView(reloadBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        rootLayout.addView(topBar)
        rootLayout.addView(progressBar)
        rootLayout.addView(homePanel)
        rootLayout.addView(webView)
        rootLayout.addView(bottomBar)

        setContentView(rootLayout)
    }

    private fun setupWebView() {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            allowFileAccess = false
            allowContentAccess = false
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val url = request?.url?.toString().orEmpty()
                if (url.isNotEmpty() && BrowserEngine.isBlockedUrl(url)) {
                    return BrowserEngine.emptyBlockedResponse()
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                progressBar.visibility = View.VISIBLE
                if (!url.isNullOrBlank()) {
                    urlInput.setText(url)
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                progressBar.visibility = View.GONE
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progressBar.progress = newProgress
                if (newProgress >= 100) {
                    progressBar.visibility = View.GONE
                }
            }
        }
    }

    private fun navigateTo(rawInput: String) {
        val targetUrl = BrowserEngine.normalizeInput(rawInput)
        urlInput.setText(targetUrl)
        homePanel.visibility = View.GONE
        webView.visibility = View.VISIBLE
        webView.loadUrl(targetUrl)
    }

    private fun showHomePanel() {
        webView.visibility = View.GONE
        progressBar.visibility = View.GONE
        homePanel.visibility = View.VISIBLE
    }

    private fun toggleAccentTheme() {
        isCyberCyan = !isCyberCyan
        accentColor = if (isCyberCyan) Color.parseColor("#06B6D4") else Color.parseColor("#8B5CF6")
        getSharedPreferences("olvera_browser_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("cyber_cyan", isCyberCyan)
            .apply()
        recreate()
    }

    private fun renderShortcuts() {
        shortcutsGrid.removeAllViews()
        val cardColor = Color.parseColor("#14141A")
        val textColor = Color.parseColor("#F4F4F5")

        shortcuts.forEachIndexed { index, item ->
            val card = Button(this).apply {
                text = item.title
                setTextColor(textColor)
                textSize = 14f
                isAllCaps = false
                setPadding(16, 28, 16, 28)
                background = GradientDrawable().apply {
                    setColor(cardColor)
                    cornerRadius = 22f
                    setStroke(2, accentColor)
                }
                setOnClickListener {
                    navigateTo(item.url)
                }
                setOnLongClickListener {
                    shortcuts.removeAt(index)
                    saveShortcuts()
                    renderShortcuts()
                    Toast.makeText(context, "تم حذف الاختصار", Toast.LENGTH_SHORT).show()
                    true
                }
            }
            val params = GridLayout.LayoutParams().apply {
                width = 0
                height = GridLayout.LayoutParams.WRAP_CONTENT
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(8, 8, 8, 8)
            }
            shortcutsGrid.addView(card, params)
        }
    }

    private fun showAddShortcutDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 20, 36, 10)
        }
        val titleField = EditText(this).apply {
            hint = "اسم الاختصار"
        }
        val urlField = EditText(this).apply {
            hint = "الرابط (مثلاً: https://example.com)"
        }
        container.addView(titleField)
        container.addView(urlField)

        AlertDialog.Builder(this)
            .setTitle("إضافة اختصار سريع")
            .setView(container)
            .setPositiveButton("حفظ") { _, _ ->
                val title = titleField.text.toString().trim()
                val url = BrowserEngine.normalizeInput(urlField.text.toString())
                if (title.isNotEmpty() && url.isNotEmpty()) {
                    shortcuts.add(QuickShortcut(title, url))
                    saveShortcuts()
                    renderShortcuts()
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun createPillButton(
        label: String,
        bgColor: Int,
        fgColor: Int,
        onClick: () -> Unit
    ): Button {
        return Button(this).apply {
            text = label
            setTextColor(fgColor)
            textSize = 13f
            isAllCaps = false
            setPadding(24, 12, 24, 12)
            background = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadius = 24f
                setStroke(1, Color.parseColor("#27272A"))
            }
            setOnClickListener { onClick() }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (webView.visibility == View.VISIBLE && webView.canGoBack()) {
            webView.goBack()
        } else if (webView.visibility == View.VISIBLE) {
            showHomePanel()
        } else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }
}
