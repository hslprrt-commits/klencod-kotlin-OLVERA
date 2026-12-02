
package com.olvera.app

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.content.Context
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.*
import android.widget.*
import android.text.InputType

class MainActivity : Activity() {

    private val bg = Color.rgb(10, 10, 11)
    private val surface = Color.rgb(25, 25, 27)
    private val surface2 = Color.rgb(37, 37, 40)
    private val silver = Color.rgb(190, 190, 195)
    private val white = Color.WHITE

    private lateinit var browser: WebView
    private lateinit var addressBar: EditText
    private lateinit var progress: ProgressBar
    private lateinit var titleView: TextView

    private lateinit var backButton: TextView
    private lateinit var forwardButton: TextView

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = bg
        window.navigationBarColor = bg

        createInterface()
        configureBrowser()

        if (savedInstanceState != null) {
            browser.restoreState(savedInstanceState)
        } else {
            browser.loadUrl("https://www.google.com")
        }
    }

    private fun createInterface() {

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }

        // Header

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(10))
        }

        val logo = TextView(this).apply {
            text = "OLVERA"
            textSize = 21f
            setTextColor(white)
            typeface = Typeface.DEFAULT_BOLD
        }

        header.addView(
            logo,
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        val shield = TextView(this).apply {
            text = "◈"
            textSize = 25f
            setTextColor(silver)
        }

        header.addView(shield)

        root.addView(header)

        // Address bar

        val addressContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = rounded(surface2, 18)
        }

        addressBar = EditText(this).apply {
            hint = "ابحث أو اكتب عنوان الموقع"
            setHintTextColor(0xFF888888.toInt())
            setTextColor(white)
            textSize = 14f
            singleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or
                    InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = null

            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_GO) {
                    navigate()
                    true
                } else false
            }
        }

        addressContainer.addView(
            addressBar,
            LinearLayout.LayoutParams(0, dp(48), 1f)
        )

        val goButton = makeButton("↗") {
            navigate()
        }

        addressContainer.addView(goButton)

        val addressParams = LinearLayout.LayoutParams(
            -1, -2
        ).apply {
            setMargins(dp(12), dp(4), dp(12), dp(10))
        }

        root.addView(addressContainer, addressParams)

        // Loading progress

        progress = ProgressBar(
            this,
            null,
            android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = 100
            progress = 0
            progressTintList =
                android.content.res.ColorStateList.valueOf(silver)
            progressBackgroundTintList =
                android.content.res.ColorStateList.valueOf(bg)
        }

        root.addView(
            progress,
            LinearLayout.LayoutParams(-1, dp(2))
        )

        // Page title

        titleView = TextView(this).apply {
            text = "الصفحة الرئيسية"
            textSize = 12f
            setTextColor(silver)
            setPadding(dp(16), dp(7), dp(16), dp(7))
        }

        root.addView(titleView)

        // Browser

        browser = WebView(this).apply {
            setBackgroundColor(bg)
        }

        root.addView(
            browser,
            LinearLayout.LayoutParams( -1, 0, 1f)
        )

        // Bottom navigation

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(5), dp(8), dp(5), dp(8))
            setBackgroundColor(surface)
        }

        backButton = makeNavButton("‹", "رجوع") {
            if (browser.canGoBack()) browser.goBack()
        }

        forwardButton = makeNavButton("›", "تقدم") {
            if (browser.canGoForward()) browser.goForward()
        }

        val homeButton = makeNavButton("⌂", "الرئيسية") {
            browser.loadUrl("https://www.google.com")
        }

        val refreshButton = makeNavButton("⟳", "تحديث") {
            browser.reload()
        }

        val menuButton = makeNavButton("⋮", "المزيد") {
            showMenu()
        }

        bottom.addView(backButton, weightParams())
        bottom.addView(forwardButton, weightParams())
        bottom.addView(homeButton, weightParams())
        bottom.addView(refreshButton, weightParams())
        bottom.addView(menuButton, weightParams())

        root.addView(bottom)

        setContentView(root)
    }

    private fun configureBrowser() {

        browser.settings.apply {

            javaScriptEnabled = true
            domStorageEnabled = true

            loadWithOverviewMode = true
            useWideViewPort = true

            builtInZoomControls = true
            displayZoomControls = false

            allowFileAccess = false
            allowContentAccess = false

            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)

            mixedContentMode =
                WebSettings.MIXED_CONTENT_NEVER_ALLOW

            cacheMode = WebSettings.LOAD_DEFAULT

            if (android.os.Build.VERSION.SDK_INT >= 26) {
                safeBrowsingEnabled = true
            }
        }

        browser.webViewClient = object : WebViewClient() {

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                return false
            }

            override fun onPageStarted(
                view: WebView?,
                url: String?,
                favicon: android.graphics.Bitmap?
            ) {
                progress.visibility = android.view.View.VISIBLE
                progress.progress = 0

                if (url != null) {
                    addressBar.setText(url)
                }
            }

            override fun onPageFinished(
                view: WebView?,
                url: String?
            ) {
                progress.visibility = android.view.View.GONE

                if (url != null) {
                    addressBar.setText(url)
                    titleView.text =
                        view?.title ?: "OLVERA"
                }

                updateNavigation()
            }

            override fun onReceivedSslError(
                view: WebView?,
                handler: SslErrorHandler?,
                error: SslError?
            ) {
                handler?.cancel()
                Toast.makeText(
                    this@MainActivity,
                    "تعذر التحقق من شهادة أمان الموقع",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        browser.webChromeClient = object : WebChromeClient() {

            override fun onProgressChanged(
                view: WebView?,
                newProgress: Int
            ) {
                progress.progress = newProgress

                progress.visibility =
                    if (newProgress >= 100)
                        android.view.View.GONE
                    else
                        android.view.View.VISIBLE
            }

            override fun onReceivedTitle(
                view: WebView?,
                title: String?
            ) {
                titleView.text = title ?: "OLVERA"
            }
        }
    }

    private fun navigate() {

        var input = addressBar.text.toString().trim()

        if (input.isEmpty()) return

        val url = when {

            input.startsWith("https://") ||
            input.startsWith("http://") -> input

            input.contains(" ") ||
            !input.contains(".") -> {
                "https://www.google.com/search?q=" +
                        java.net.URLEncoder.encode(input, "UTF-8")
            }

            else -> "https://$input"
        }

        browser.loadUrl(url)

        val manager = getSystemService(
            Context.INPUT_METHOD_SERVICE
        ) as InputMethodManager

        manager.hideSoftInputFromWindow(
            addressBar.windowToken,
            0
        )

        addressBar.clearFocus()
    }

    private fun showMenu() {

        val options = arrayOf(
            "الصفحة الرئيسية",
            "إعادة تحميل الصفحة",
            "نسخ الرابط",
            "مشاركة الرابط",
            "معلومات الصفحة"
        )

        AlertDialog.Builder(this)
            .setTitle("OLVERA")
            .setItems(options) { _, index ->

                when (index) {

                    0 -> browser.loadUrl(
                        "https://www.google.com"
                    )

                    1 -> browser.reload()

                    2 -> {
                        val clipboard =
                            getSystemService(CLIPBOARD_SERVICE)
                                    as android.content.ClipboardManager

                        clipboard.setPrimaryClip(
                            android.content.ClipData.newPlainText(
                                "URL",
                                browser.url ?: ""
                            )
                        )

                        toast("تم نسخ الرابط")
                    }

                    3 -> {
                        val intent =
                            android.content.Intent(
                                android.content.Intent.ACTION_SEND
                            ).apply {
                                type = "text/plain"
                                putExtra(
                                    android.content.Intent.EXTRA_TEXT,
                                    browser.url ?: ""
                                )
                            }

                        startActivity(
                            android.content.Intent.createChooser(
                                intent,
                                "مشاركة الرابط"
                            )
                        )
                    }

                    4 -> {
                        AlertDialog.Builder(this)
                            .setTitle("معلومات الصفحة")
                            .setMessage(
                                "العنوان: ${browser.title}\n\n" +
                                "الرابط: ${browser.url}"
                            )
                            .setPositiveButton("إغلاق", null)
                            .show()
                    }
                }
            }
            .show()
    }

    private fun updateNavigation() {
        backButton.alpha =
            if (browser.canGoBack()) 1f else 0.4f

        forwardButton.alpha =
            if (browser.canGoForward()) 1f else 0.4f
    }

    private fun rounded(
        color: Int,
        radius: Int
    ) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun makeButton(
        text: String,
        action: () -> Unit
    ) = TextView(this).apply {
        this.text = text
        textSize = 20f
        gravity = Gravity.CENTER
        setTextColor(white)
        setPadding(dp(12), dp(5), dp(12), dp(5))
        setOnClickListener { action() }
    }

    private fun makeNavButton(
        icon: String,
        label: String,
        action: () -> Unit
    ) = LinearLayout(this).apply {

        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER

        val iconView = TextView(this@MainActivity).apply {
            text = icon
            textSize = 25f
            gravity = Gravity.CENTER
            setTextColor(silver)
        }

        val textView = TextView(this@MainActivity).apply {
            text = label
            textSize = 10f
            gravity = Gravity.CENTER
            setTextColor(white)
        }

        addView(iconView)
        addView(textView)

        setOnClickListener { action() }
    }

    private fun weightParams() =
        LinearLayout.LayoutParams(0, -2, 1f)

    private fun toast(message: String) {
        Toast.makeText(
            this,
            message,
            Toast.LENGTH_SHORT
        ).show()
    }

    override fun onBackPressed() {
        if (::browser.isInitialized && browser.canGoBack()) {
            browser.goBack()
        } else {
            super.onBackPressed()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::browser.isInitialized) {
            browser.saveState(outState)
        }
    }

    override fun onDestroy() {
        if (::browser.isInitialized) {
            browser.stopLoading()
            browser.loadUrl("about:blank")
            browser.removeAllViews()
            browser.destroy()
        }
        super.onDestroy()
    }
}
