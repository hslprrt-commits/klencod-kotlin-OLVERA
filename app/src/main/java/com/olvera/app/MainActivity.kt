
package com.olvera.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.webkit.*
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

data class QuickShortcut(
    val title: String,
    val url: String
)

data class SearchResult(
    val id: Long,
    val url: String,
    val title: String,
    val description: String,
    val domain: String
)

object BrowserEngine {

    private val blockedDomains = setOf(
        "doubleclick.net",
        "googlesyndication.com",
        "adservice.google.com",
        "taboola.com",
        "outbrain.com",
        "ads.yahoo.com"
    )

    fun normalizeInput(raw: String): String {
        val value = raw.trim()

        if (value.startsWith("https://", true) ||
            value.startsWith("http://", true)
        ) {
            return value
        }

        return "https://$value"
    }

    fun isWebsiteAddress(raw: String): Boolean {
        val value = raw.trim()

        if (value.isEmpty() || value.contains(" ")) {
            return false
        }

        val uri = android.net.Uri.parse(value)

        if (uri.scheme == "http" || uri.scheme == "https") {
            return !uri.host.isNullOrBlank()
        }

        return Regex(
            """^(localhost|([a-zA-Z0-9-]+\.)+[a-zA-Z]{2,})(:\d+)?(/.*)?$"""
        ).matches(value)
    }

    fun isBlockedUrl(url: String): Boolean {
        val host = try {
            android.net.Uri.parse(url).host
                ?.lowercase(Locale.ROOT)
                ?: return false
        } catch (_: Exception) {
            return false
        }

        return blockedDomains.any {
            host == it || host.endsWith(".$it")
        }
    }

    fun blockedResponse(): WebResourceResponse {
        return WebResourceResponse(
            "text/plain",
            "utf-8",
            204,
            "No Content",
            emptyMap(),
            java.io.ByteArrayInputStream(ByteArray(0))
        )
    }
}

class MainActivity : Activity() {

    private val bgColor = Color.rgb(9, 9, 9)
    private val surface = Color.rgb(24, 24, 24)
    private val surfaceLight = Color.rgb(34, 34, 34)
    private val border = Color.rgb(55, 55, 55)
    private val primary = Color.rgb(245, 245, 245)
    private val secondary = Color.rgb(163, 163, 163)

    private lateinit var root: LinearLayout
    private lateinit var topBar: LinearLayout
    private lateinit var bottomBar: LinearLayout
    private lateinit var urlInput: EditText
    private lateinit var progress: ProgressBar
    private lateinit var homePanel: ScrollView
    private lateinit var webView: WebView
    private lateinit var shortcutsGrid: GridLayout
    private lateinit var pageTitle: TextView

    private lateinit var searchResultsContainer: LinearLayout
    private lateinit var searchStatus: TextView

    private val shortcuts = mutableListOf<QuickShortcut>()
    private val history = mutableListOf<String>()
    private val favorites = mutableListOf<String>()

    private val searchExecutor: ExecutorService =
        Executors.newSingleThreadExecutor()

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var searchRequestId = 0

    private var english = false
    private var pageLoading = false

    private val prefs by lazy {
        getSharedPreferences("olvera_browser", Context.MODE_PRIVATE)
    }

    private fun text(ar: String, en: String): String {
        return if (english) en else ar
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        english = prefs.getBoolean("english", false)

        loadData()
        buildInterface()
        configureBrowser()
        renderShortcuts()
        showHome()
    }

    // ---------------------------------------------------------
    // STORAGE
    // ---------------------------------------------------------

    private fun loadData() {
        shortcuts.clear()
        history.clear()
        favorites.clear()

        val saved = prefs.getString("shortcuts", null)

        if (saved == null) {
            shortcuts.addAll(
                listOf(
                    QuickShortcut(
                        "GitHub",
                        "https://github.com"
                    ),
                    QuickShortcut(
                        "Wikipedia",
                        "https://ar.wikipedia.org"
                    ),
                    QuickShortcut(
                        "MDN",
                        "https://developer.mozilla.org"
                    ),
                    QuickShortcut(
                        "YouTube",
                        "https://m.youtube.com"
                    )
                )
            )

            saveShortcuts()
        } else {
            try {
                val array = JSONArray(saved)

                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)

                    shortcuts.add(
                        QuickShortcut(
                            item.getString("title"),
                            item.getString("url")
                        )
                    )
                }
            } catch (_: Exception) {
                shortcuts.clear()
            }
        }

        loadStringList("history", history)
        loadStringList("favorites", favorites)
    }

    private fun loadStringList(
        key: String,
        destination: MutableList<String>
    ) {
        try {
            val array = JSONArray(
                prefs.getString(key, "[]")
            )

            for (i in 0 until array.length()) {
                destination.add(array.getString(i))
            }
        } catch (_: Exception) {
            destination.clear()
        }
    }

    private fun saveShortcuts() {
        val array = JSONArray()

        shortcuts.forEach {
            array.put(
                JSONObject()
                    .put("title", it.title)
                    .put("url", it.url)
            )
        }

        prefs.edit()
            .putString("shortcuts", array.toString())
            .apply()
    }

    private fun saveStringList(
        key: String,
        list: List<String>
    ) {
        val array = JSONArray()

        list.forEach {
            array.put(it)
        }

        prefs.edit()
            .putString(key, array.toString())
            .apply()
    }

    // ---------------------------------------------------------
    // UI HELPERS
    // ---------------------------------------------------------

    private fun rounded(
        color: Int,
        radius: Float = 18f,
        stroke: Int = border
    ): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius
            setStroke(1, stroke)
        }
    }

    private fun makeText(
        value: String,
        size: Float,
        color: Int = primary,
        bold: Boolean = false
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)

            if (bold) {
                typeface = Typeface.DEFAULT_BOLD
            }

            gravity = Gravity.CENTER_VERTICAL
        }
    }

    private fun makeButton(
        label: String,
        action: () -> Unit
    ): TextView {
        return TextView(this).apply {
            text = label
            textSize = 13f
            setTextColor(primary)
            gravity = Gravity.CENTER
            setPadding(15, 12, 15, 12)
            background = rounded(surfaceLight, 15f)

            setOnClickListener {
                action()
            }
        }
    }

    // ---------------------------------------------------------
    // MAIN INTERFACE
    // ---------------------------------------------------------

    private fun buildInterface() {

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgColor)
        }

        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(12, 12, 12, 12)
            setBackgroundColor(surface)
        }

        val homeButton = makeButton("⌂") {
            showHome()
        }

        urlInput = EditText(this).apply {
            hint = text(
                "ابحث في IRAQI أو اكتب عنوان الموقع",
                "Search IRAQI or enter address"
            )

            setHintTextColor(secondary)
            setTextColor(primary)
            textSize = 14f
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_GO
            setPadding(15, 12, 15, 12)
            background = rounded(bgColor, 20f)

            setOnEditorActionListener { _, actionId, event ->

                if (
                    actionId == EditorInfo.IME_ACTION_GO ||
                    event?.keyCode == KeyEvent.KEYCODE_ENTER
                ) {
                    navigateTo(urlInput.text.toString())
                    true
                } else {
                    false
                }
            }
        }

        val goButton = makeButton("➜") {
            navigateTo(urlInput.text.toString())
        }

        topBar.addView(homeButton)

        topBar.addView(
            urlInput,
            LinearLayout.LayoutParams(0, -2, 1f).apply {
                marginStart = 8
                marginEnd = 8
            }
        )

        topBar.addView(goButton)

        progress = ProgressBar(
            this,
            null,
            android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = 100
            progress = 0

            progressTintList =
                android.content.res.ColorStateList.valueOf(secondary)

            visibility = View.GONE
        }

        homePanel = ScrollView(this).apply {
            setPadding(18, 22, 18, 20)
            setBackgroundColor(bgColor)
        }

        val homeContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val logo = makeText(
            "OLVERA",
            25f,
            primary,
            true
        )

        val languageButton = makeButton(
            if (english) "AR" else "EN"
        ) {
            english = !english
            prefs.edit()
                .putBoolean("english", english)
                .apply()

            recreate()
        }

        heading.addView(
            logo,
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        heading.addView(languageButton)

        pageTitle = makeText(
            text(
                "متصفحك الخاص",
                "Your private browser"
            ),
            14f,
            secondary
        )

        searchStatus = makeText(
            text(
                "محرك البحث IRAQI",
                "IRAQI Search Engine"
            ),
            13f,
            secondary
        ).apply {
            setPadding(2, 18, 2, 8)
        }

        searchResultsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val securityCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 15, 16, 15)
            background = rounded(surface)
        }

        securityCard.addView(
            makeText(
                text(
                    "حالة الحماية",
                    "Protection status"
                ),
                15f,
                primary,
                true
            )
        )

        securityCard.addView(
            makeText(
                text(
                    "حجب نطاقات إعلانية معروفة • منع المحتوى المختلط",
                    "Known ad domains blocked • Mixed content disabled"
                ),
                12f,
                secondary
            ).apply {
                setPadding(0, 8, 0, 0)
            }
        )

        val section = makeText(
            text(
                "اختصارات المواقع",
                "Quick shortcuts"
            ),
            16f,
            primary,
            true
        ).apply {
            setPadding(2, 22, 2, 10)
        }

        shortcutsGrid = GridLayout(this).apply {
            columnCount = 2
        }

        val addButton = makeButton(
            text(
                "+ إضافة اختصار",
                "+ Add shortcut"
            )
        ) {
            addShortcutDialog()
        }.apply {
            setPadding(12, 16, 12, 16)
        }

        homeContent.addView(heading)
        homeContent.addView(pageTitle)

        homeContent.addView(searchStatus)

        homeContent.addView(
            searchResultsContainer,
            LinearLayout.LayoutParams(-1, -2)
        )

        homeContent.addView(
            securityCard,
            LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = 22
            }
        )

        homeContent.addView(section)
        homeContent.addView(shortcutsGrid)

        homeContent.addView(
            addButton,
            LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = 12
            }
        )

        val toolsTitle = makeText(
            text(
                "أدوات المتصفح",
                "Browser tools"
            ),
            16f,
            primary,
            true
        ).apply {
            setPadding(2, 25, 2, 12)
        }

        val tools = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        tools.addView(
            makeButton(
                text("★ المفضلة", "★ Favorites")
            ) {
                showListDialog(
                    favorites,
                    text("المفضلة", "Favorites")
                )
            }
        )

        tools.addView(
            makeButton(
                text("◷ سجل التصفح", "◷ History")
            ) {
                showListDialog(
                    history,
                    text("سجل التصفح", "History")
                )
            }.apply {
                setPadding(12, 15, 12, 15)
            }
        )

        homeContent.addView(toolsTitle)
        homeContent.addView(tools)

        homePanel.addView(homeContent)

        webView = WebView(this).apply {
            setBackgroundColor(bgColor)
            visibility = View.GONE
        }

        bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(7, 9, 7, 9)
            setBackgroundColor(surface)
        }

        bottomBar.addView(
            makeButton("‹") {
                if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    showHome()
                }
            },
            weightParams()
        )

        bottomBar.addView(
            makeButton("›") {
                if (webView.canGoForward()) {
                    webView.goForward()
                }
            },
            weightParams()
        )

        bottomBar.addView(
            makeButton("↻") {
                webView.reload()
            },
            weightParams()
        )

        bottomBar.addView(
            makeButton("★") {
                addCurrentFavorite()
            },
            weightParams()
        )

        bottomBar.addView(
            makeButton("⋮") {
                showBrowserMenu()
            },
            weightParams()
        )

        root.addView(topBar)
        root.addView(progress)

        root.addView(
            homePanel,
            LinearLayout.LayoutParams(-1, 0, 1f)
        )

        root.addView(
            webView,
            LinearLayout.LayoutParams(-1, 0, 1f)
        )

        root.addView(bottomBar)

        setContentView(root)
    }

    private fun weightParams(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(0, -2, 1f).apply {
            marginStart = 3
            marginEnd = 3
        }
    }

    // ---------------------------------------------------------
    // IRAQI SEARCH ENGINE
    // ---------------------------------------------------------

    private fun searchIraqi(rawQuery: String) {

        val query = rawQuery.trim()

        if (query.isEmpty()) return

        if (query.length > 200) {
            Toast.makeText(
                this,
                text(
                    "عبارة البحث طويلة جداً",
                    "Search query is too long"
                ),
                Toast.LENGTH_SHORT
            ).show()

            return
        }

        val requestId = ++searchRequestId

        webView.stopLoading()
        webView.visibility = View.GONE
        homePanel.visibility = View.VISIBLE

        searchResultsContainer.removeAllViews()

        searchStatus.text = text(
            "جاري البحث في IRAQI...",
            "Searching IRAQI..."
        )

        searchExecutor.execute {

            var connection: HttpURLConnection? = null

            try {

                val supabaseUrl =
                    BuildConfig.SUPABASE_URL.trimEnd('/')

                val publishableKey =
                    BuildConfig.SUPABASE_PUBLISHABLE_KEY

                if (supabaseUrl.isBlank()) {
                    throw Exception("Supabase URL is missing")
                }

                if (publishableKey.isBlank()) {
                    throw Exception(
                        "Supabase publishable key is missing"
                    )
                }

                connection = URL(
                    "$supabaseUrl/rest/v1/rpc/search_olvera"
                ).openConnection() as HttpURLConnection

                connection.requestMethod = "POST"
                connection.connectTimeout = 15000
                connection.readTimeout = 20000
                connection.doOutput = true

                connection.setRequestProperty(
                    "apikey",
                    publishableKey
                )

                connection.setRequestProperty(
                    "Authorization",
                    "Bearer $publishableKey"
                )

                connection.setRequestProperty(
                    "Content-Type",
                    "application/json"
                )

                connection.setRequestProperty(
                    "Accept",
                    "application/json"
                )

                val body = JSONObject()
                    .put("p_query", query)
                    .put("p_limit", 20)
                    .toString()

                connection.outputStream.use { output ->
                    output.write(
                        body.toByteArray(Charsets.UTF_8)
                    )
                }

                val responseCode = connection.responseCode

                val responseStream =
                    if (responseCode in 200..299) {
                        connection.inputStream
                    } else {
                        connection.errorStream
                    }

                val response =
                    responseStream?.bufferedReader()?.use {
                        it.readText()
                    } ?: ""

                if (responseCode !in 200..299) {
                    throw Exception(
                        "HTTP $responseCode: $response"
                    )
                }

                val jsonArray = JSONArray(response)

                val results = mutableListOf<SearchResult>()

                for (i in 0 until jsonArray.length()) {

                    val item = jsonArray.getJSONObject(i)

                    val resultUrl =
                        item.optString("url", "")

                    val uri =
                        android.net.Uri.parse(resultUrl)

                    val validUrl =
                        (uri.scheme == "https" ||
                         uri.scheme == "http") &&
                         !uri.host.isNullOrBlank()

                    if (validUrl) {

                        results.add(
                            SearchResult(
                                id = item.optLong("id"),
                                url = resultUrl,
                                title = item.optString(
                                    "title",
                                    "Untitled"
                                ),
                                description = item.optString(
                                    "description",
                                    ""
                                ),
                                domain = item.optString(
                                    "domain",
                                    uri.host ?: ""
                                )
                            )
                        )
                    }
                }

                mainHandler.post {

                    if (
                        !isFinishing &&
                        requestId == searchRequestId
                    ) {
                        renderSearchResults(results)
                    }
                }

            } catch (e: Exception) {

                mainHandler.post {

                    if (
                        !isFinishing &&
                        requestId == searchRequestId
                    ) {

                        searchStatus.text = text(
                            "تعذر تنفيذ البحث. تحقق من الاتصال وحاول مجدداً.",
                            "Search failed. Check your connection and try again."
                        )

                        Toast.makeText(
                            this,
                            e.message ?: "Search error",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }

            } finally {
                connection?.disconnect()
            }
        }
    }

    private fun renderSearchResults(
        results: List<SearchResult>
    ) {

        searchResultsContainer.removeAllViews()

        if (results.isEmpty()) {

            searchStatus.text = text(
                "لم يتم العثور على نتائج.",
                "No results found."
            )

            return
        }

        searchStatus.text = text(
            "نتائج IRAQI: ${results.size}",
            "IRAQI results: ${results.size}"
        )

        results.forEach { result ->

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(16, 14, 16, 14)
                background = rounded(surface)
                isClickable = true
                isFocusable = true

                setOnClickListener {
                    navigateTo(result.url)
                }
            }

            card.addView(
                makeText(
                    result.title,
                    16f,
                    primary,
                    true
                )
            )

            card.addView(
                makeText(
                    result.domain,
                    12f,
                    secondary
                ).apply {
                    setPadding(0, 5, 0, 5)
                }
            )

            if (result.description.isNotBlank()) {

                card.addView(
                    makeText(
                        result.description,
                        13f,
                        secondary
                    )
                )
            }

            searchResultsContainer.addView(
                card,
                LinearLayout.LayoutParams(-1, -2).apply {
                    bottomMargin = 10
                }
            )
        }
    }

    // ---------------------------------------------------------
    // WEB BROWSER
    // ---------------------------------------------------------

    private fun configureBrowser() {

        webView.settings.apply {

            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true

            builtInZoomControls = true
            displayZoomControls = false

            mixedContentMode =
                WebSettings.MIXED_CONTENT_NEVER_ALLOW

            allowFileAccess = false
            allowContentAccess = false

            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)

            cacheMode = WebSettings.LOAD_DEFAULT
        }

        webView.webViewClient = object : WebViewClient() {

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {

                val uri = request?.url ?: return false

                val scheme =
                    uri.scheme?.lowercase(Locale.ROOT)

                return scheme != "http" && scheme != "https"
            }

            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {

                val url =
                    request?.url?.toString() ?: return null

                return if (BrowserEngine.isBlockedUrl(url)) {
                    BrowserEngine.blockedResponse()
                } else {
                    null
                }
            }

            override fun onPageStarted(
                view: WebView?,
                url: String?,
                favicon: Bitmap?
            ) {

                pageLoading = true
                progress.visibility = View.VISIBLE

                url?.let {
                    urlInput.setText(it)
                }
            }

            override fun onPageFinished(
                view: WebView?,
                url: String?
            ) {

                pageLoading = false
                progress.visibility = View.GONE

                if (
                    !url.isNullOrBlank() &&
                    url.startsWith("http")
                ) {

                    addHistory(url)
                    pageTitle.text = url
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {

                if (request?.isForMainFrame == true) {

                    Toast.makeText(
                        this@MainActivity,
                        text(
                            "تعذر تحميل الصفحة",
                            "Unable to load page"
                        ),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }

            override fun onReceivedSslError(
                view: WebView?,
                handler: SslErrorHandler?,
                error: android.net.http.SslError?
            ) {
                handler?.cancel()
            }
        }

        webView.webChromeClient = object : WebChromeClient() {

            override fun onProgressChanged(
                view: WebView?,
                value: Int
            ) {

                progress.progress = value

                progress.visibility =
                    if (value >= 100) {
                        View.GONE
                    } else {
                        View.VISIBLE
                    }
            }

            override fun onReceivedTitle(
                view: WebView?,
                title: String?
            ) {

                if (!title.isNullOrBlank()) {
                    pageTitle.text = title
                }
            }
        }
    }

    // ---------------------------------------------------------
    // NAVIGATION
    // ---------------------------------------------------------

    private fun navigateTo(raw: String) {

        val value = raw.trim()

        if (value.isEmpty()) return

        if (!BrowserEngine.isWebsiteAddress(value)) {

            urlInput.setText(value)
            searchIraqi(value)

            return
        }

        val url = BrowserEngine.normalizeInput(value)
        val uri = android.net.Uri.parse(url)

        if (
            (uri.scheme != "http" && uri.scheme != "https") ||
            uri.host.isNullOrBlank()
        ) {

            Toast.makeText(
                this,
                text(
                    "رابط غير صالح",
                    "Invalid URL"
                ),
                Toast.LENGTH_SHORT
            ).show()

            return
        }

        searchRequestId++

        urlInput.setText(url)

        homePanel.visibility = View.GONE
        webView.visibility = View.VISIBLE

        webView.loadUrl(url)
    }

    private fun showHome() {

        searchRequestId++

        webView.stopLoading()
        webView.visibility = View.GONE

        homePanel.visibility = View.VISIBLE
        progress.visibility = View.GONE

        urlInput.setText("")

        searchStatus.text = text(
            "محرك البحث IRAQI",
            "IRAQI Search Engine"
        )
    }

    // ---------------------------------------------------------
    // HISTORY AND FAVORITES
    // ---------------------------------------------------------

    private fun addHistory(url: String) {

        history.remove(url)
        history.add(0, url)

        if (history.size > 100) {
            history.removeAt(history.lastIndex)
        }

        saveStringList("history", history)
    }

    private fun addCurrentFavorite() {

        val url = webView.url ?: return

        if (!favorites.contains(url)) {

            favorites.add(0, url)

            saveStringList("favorites", favorites)

            Toast.makeText(
                this,
                text(
                    "تمت الإضافة للمفضلة",
                    "Added to favorites"
                ),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    // ---------------------------------------------------------
    // SHORTCUTS
    // ---------------------------------------------------------

    private fun renderShortcuts() {

        shortcutsGrid.removeAllViews()

        shortcuts.forEachIndexed { index, item ->

            val card = TextView(this).apply {

                text = item.title
                textSize = 14f
                setTextColor(primary)

                gravity = Gravity.CENTER
                setPadding(10, 24, 10, 24)

                background = rounded(surface)

                setOnClickListener {
                    navigateTo(item.url)
                }

                setOnLongClickListener {

                    AlertDialog.Builder(this@MainActivity)
                        .setTitle(item.title)
                        .setItems(
                            arrayOf(
                                text("فتح", "Open"),
                                text("حذف", "Delete")
                            )
                        ) { _, which ->

                            if (which == 0) {

                                navigateTo(item.url)

                            } else {

                                shortcuts.removeAt(index)

                                saveShortcuts()
                                renderShortcuts()
                            }
                        }
                        .show()

                    true
                }
            }

            shortcutsGrid.addView(
                card,
                GridLayout.LayoutParams().apply {
                    width = 0
                    height = -2

                    columnSpec = GridLayout.spec(
                        GridLayout.UNDEFINED,
                        1f
                    )

                    setMargins(5, 5, 5, 5)
                }
            )
        }
    }

    private fun addShortcutDialog() {

        val titleField = EditText(this).apply {
            hint = text(
                "اسم الموقع",
                "Website name"
            )
        }

        val urlField = EditText(this).apply {
            hint = "https://example.com"
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(25, 10, 25, 5)

            addView(titleField)
            addView(urlField)
        }

        AlertDialog.Builder(this)
            .setTitle(
                text(
                    "إضافة اختصار",
                    "Add shortcut"
                )
            )
            .setView(layout)
            .setPositiveButton(
                text("حفظ", "Save")
            ) { _, _ ->

                val title =
                    titleField.text.toString().trim()

                val rawUrl =
                    urlField.text.toString().trim()

                if (
                    title.isNotBlank() &&
                    BrowserEngine.isWebsiteAddress(rawUrl)
                ) {

                    val url =
                        BrowserEngine.normalizeInput(rawUrl)

                    shortcuts.add(
                        QuickShortcut(title, url)
                    )

                    saveShortcuts()
                    renderShortcuts()

                } else {

                    Toast.makeText(
                        this,
                        text(
                            "تحقق من الاسم ورابط الموقع",
                            "Check the name and website address"
                        ),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            .setNegativeButton(
                text("إلغاء", "Cancel"),
                null
            )
            .show()
    }

    // ---------------------------------------------------------
    // LIST DIALOGS
    // ---------------------------------------------------------

    private fun showListDialog(
        items: MutableList<String>,
        title: String
    ) {

        val labels = items.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle(title)
            .setItems(labels) { _, index ->

                if (index in labels.indices) {
                    navigateTo(labels[index])
                }
            }
            .setNeutralButton(
                text("مسح الكل", "Clear all")
            ) { _, _ ->

                items.clear()

                saveStringList(
                    if (items === history) {
                        "history"
                    } else {
                        "favorites"
                    },
                    items
                )
            }
            .setNegativeButton(
                text("إغلاق", "Close"),
                null
            )
            .show()
    }

    // ---------------------------------------------------------
    // BROWSER MENU
    // ---------------------------------------------------------

    private fun showBrowserMenu() {

        val options = arrayOf(
            text("الصفحة الرئيسية", "Home"),
            text("المفضلة", "Favorites"),
            text("سجل التصفح", "History"),
            text("مسح بيانات الجلسة", "Clear session"),
            text("تغيير اللغة", "Change language")
        )

        AlertDialog.Builder(this)
            .setTitle("OLVERA")
            .setItems(options) { _, index ->

                when (index) {

                    0 -> showHome()

                    1 -> showListDialog(
                        favorites,
                        options[1]
                    )

                    2 -> showListDialog(
                        history,
                        options[2]
                    )

                    3 -> clearSession()

                    4 -> {

                        english = !english

                        prefs.edit()
                            .putBoolean("english", english)
                            .apply()

                        recreate()
                    }
                }
            }
            .show()
    }

    // ---------------------------------------------------------
    // CLEAR SESSION
    // ---------------------------------------------------------

    private fun clearSession() {

        AlertDialog.Builder(this)
            .setTitle(
                text(
                    "مسح بيانات التصفح",
                    "Clear browsing data"
                )
            )
            .setMessage(
                text(
                    "سيتم مسح سجل التصفح والكوكيز وذاكرة المواقع.",
                    "History, cookies and website storage will be cleared."
                )
            )
            .setPositiveButton(
                text("مسح", "Clear")
            ) { _, _ ->

                history.clear()

                saveStringList("history", history)

                CookieManager.getInstance()
                    .removeAllCookies(null)

                CookieManager.getInstance().flush()

                webView.clearCache(true)
                webView.clearHistory()
                webView.clearFormData()
                webView.clearSslPreferences()

                Toast.makeText(
                    this,
                    text(
                        "تم مسح بيانات التصفح",
                        "Browsing data cleared"
                    ),
                    Toast.LENGTH_SHORT
                ).show()

                showHome()
            }
            .setNegativeButton(
                text("إلغاء", "Cancel"),
                null
            )
            .show()
    }

    // ---------------------------------------------------------
    // BACK BUTTON
    // ---------------------------------------------------------

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {

        when {

            webView.visibility == View.VISIBLE &&
            webView.canGoBack() -> {
                webView.goBack()
            }

            webView.visibility == View.VISIBLE -> {
                showHome()
            }

            else -> {
                super.onBackPressed()
            }
        }
    }

    // ---------------------------------------------------------
    // DESTROY
    // ---------------------------------------------------------

    override fun onDestroy() {

        searchRequestId++

        searchExecutor.shutdownNow()

        if (::webView.isInitialized) {
            webView.stopLoading()
            webView.destroy()
        }

        super.onDestroy()
    }
}
