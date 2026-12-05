package com.example.videodownloader

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.net.URLEncoder

class BrowserActivity : AppCompatActivity() {

    private lateinit var web: WebView
    private lateinit var urlBox: EditText
    private lateinit var progress: ProgressBar
    private lateinit var downloadBtn: TextView
    private lateinit var backBtn: TextView
    private lateinit var forwardBtn: TextView
    private var fetchToken = 0
    private var loadingDialog: AlertDialog? = null

    private val cBg = Color.parseColor("#0F1220")
    private val cCard = Color.parseColor("#1A1F36")
    private val cField = Color.parseColor("#252B48")
    private val cAccent1 = Color.parseColor("#7C4DFF")
    private val cAccent2 = Color.parseColor("#00B8D9")
    private val cMuted = Color.parseColor("#9AA3C0")

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun shape(color: Int, r: Int): GradientDrawable {
        val d = GradientDrawable()
        d.setColor(color)
        d.cornerRadius = dp(r).toFloat()
        return d
    }

    private fun gradient(r: Int): GradientDrawable {
        val d = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(cAccent1, cAccent2)
        )
        d.cornerRadius = dp(r).toFloat()
        return d
    }

    private fun ripple(content: GradientDrawable, r: Int): RippleDrawable {
        return RippleDrawable(
            ColorStateList.valueOf(Color.parseColor("#33FFFFFF")),
            content,
            shape(Color.BLACK, r)
        )
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
    }

    private fun barButton(text: String): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = 18f
        t.setTextColor(Color.WHITE)
        t.gravity = Gravity.CENTER
        t.isClickable = true
        t.background = ripple(shape(cField, 12), 12)
        return t
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = cBg
        window.navigationBarColor = cBg
        buildScreen()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (web.canGoBack()) web.goBack() else finish()
            }
        })
        val start = intent.getStringExtra("url") ?: "https://www.google.com"
        web.loadUrl(start)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun buildScreen() {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(cBg)
        root.layoutDirection = View.LAYOUT_DIRECTION_LTR

        // الشريط العلوي
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(8), dp(8), dp(8), dp(8))

        val closeBtn = barButton("✖")
        closeBtn.setOnClickListener { finish() }
        bar.addView(closeBtn, LinearLayout.LayoutParams(dp(44), dp(44)))

        urlBox = EditText(this)
        urlBox.hint = "ابحث أو اكتب رابط"
        urlBox.setHintTextColor(Color.parseColor("#6B7494"))
        urlBox.setTextColor(Color.WHITE)
        urlBox.textSize = 14f
        urlBox.isSingleLine = true
        urlBox.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        urlBox.imeOptions = EditorInfo.IME_ACTION_GO
        urlBox.background = shape(cField, 12)
        urlBox.setPadding(dp(12), 0, dp(12), 0)
        urlBox.setSelectAllOnFocus(true)
        urlBox.setOnEditorActionListener { _, actionId, event ->
            val enter = event != null &&
                event.keyCode == KeyEvent.KEYCODE_ENTER &&
                event.action == KeyEvent.ACTION_DOWN
            if (actionId == EditorInfo.IME_ACTION_GO || enter) {
                go(urlBox.text.toString())
                true
            } else {
                false
            }
        }
        val ulp = LinearLayout.LayoutParams(0, dp(44), 1f)
        ulp.marginStart = dp(6)
        ulp.marginEnd = dp(6)
        bar.addView(urlBox, ulp)

        val reloadBtn = barButton("⟳")
        reloadBtn.setOnClickListener { web.reload() }
        bar.addView(reloadBtn, LinearLayout.LayoutParams(dp(44), dp(44)))
        root.addView(bar, LinearLayout.LayoutParams(MATCH, WRAP))

        // شريط التقدم
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        progress.max = 100
        progress.progressTintList = ColorStateList.valueOf(cAccent2)
        progress.progressBackgroundTintList = ColorStateList.valueOf(cCard)
        progress.visibility = View.INVISIBLE
        root.addView(progress, LinearLayout.LayoutParams(MATCH, dp(3)))

        // المتصفح
        web = WebView(this)
        val s = web.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.loadWithOverviewMode = true
        s.useWideViewPort = true
        s.builtInZoomControls = true
        s.displayZoomControls = false
        s.mediaPlaybackRequiresUserGesture = true
        s.userAgentString = s.userAgentString.replace("; wv", "")
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val u = request?.url?.toString() ?: return true
                return !(u.startsWith("http://") || u.startsWith("https://"))
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (url != null) setUrlText(url)
                refreshNav()
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                refreshNav()
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                if (url != null) setUrlText(url)
                refreshNav()
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progress.progress = newProgress
                progress.visibility = if (newProgress in 1..99) View.VISIBLE else View.INVISIBLE
            }
        }
        root.addView(web, LinearLayout.LayoutParams(MATCH, 0, 1f))

        // الشريط السفلي
        val bottom = LinearLayout(this)
        bottom.orientation = LinearLayout.HORIZONTAL
        bottom.gravity = Gravity.CENTER_VERTICAL
        bottom.setPadding(dp(8), dp(8), dp(8), dp(8))
        bottom.setBackgroundColor(cBg)

        backBtn = barButton("◀")
        backBtn.setOnClickListener {
            if (web.canGoBack()) web.goBack()
        }
        bottom.addView(backBtn, LinearLayout.LayoutParams(dp(52), dp(52)))

        forwardBtn = barButton("▶")
        forwardBtn.setOnClickListener {
            if (web.canGoForward()) web.goForward()
        }
        val flp = LinearLayout.LayoutParams(dp(52), dp(52))
        flp.marginStart = dp(6)
        bottom.addView(forwardBtn, flp)

        downloadBtn = TextView(this)
        downloadBtn.textSize = 16f
        downloadBtn.gravity = Gravity.CENTER
        downloadBtn.setTypeface(null, Typeface.BOLD)
        downloadBtn.isClickable = true
        downloadBtn.setOnClickListener { onDownloadClicked() }
        val dlp = LinearLayout.LayoutParams(0, dp(52), 1f)
        dlp.marginStart = dp(8)
        bottom.addView(downloadBtn, dlp)
        root.addView(bottom, LinearLayout.LayoutParams(MATCH, WRAP))

        setContentView(root)
        refreshNav()
    }

    // ---------- التصفح ----------

    private fun setUrlText(u: String) {
        if (!urlBox.hasFocus()) urlBox.setText(u)
    }

    private fun go(raw: String) {
        val t = raw.trim()
        if (t.isEmpty()) return
        val url = when {
            t.startsWith("http://") || t.startsWith("https://") -> t
            !t.contains(" ") && t.contains(".") -> "https://$t"
            else -> "https://www.google.com/search?q=" + URLEncoder.encode(t, "UTF-8")
        }
        web.loadUrl(url)
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(urlBox.windowToken, 0)
        urlBox.clearFocus()
        web.requestFocus()
    }

    private fun looksLikeVideo(u: String): Boolean {
        val l = u.lowercase()
        val yt = l.contains("youtube.com/watch") ||
            l.contains("youtube.com/shorts/") ||
            l.contains("youtu.be/")
        val fb = (l.contains("facebook.com") &&
            (l.contains("/videos/") || l.contains("/watch") || l.contains("/reel"))) ||
            l.contains("fb.watch")
        val ig = l.contains("instagram.com") &&
            (l.contains("/reel/") || l.contains("/reels/") || l.contains("/p/") || l.contains("/tv/"))
        val tt = (l.contains("tiktok.com") && (l.contains("/video/") || l.contains("/t/"))) ||
            l.contains("vm.tiktok.com")
        val x = (l.contains("x.com") || l.contains("twitter.com")) && l.contains("/status/")
        return yt || fb || ig || tt || x
    }

    private fun refreshNav() {
        backBtn.alpha = if (web.canGoBack()) 1f else 0.4f
        forwardBtn.alpha = if (web.canGoForward()) 1f else 0.4f
        val video = looksLikeVideo(web.url ?: "")
        downloadBtn.text = if (video) "⬇  تحميل الفيديو ده" else "⬇  جرّب تحميل الصفحة دي"
        downloadBtn.setTextColor(if (video) Color.WHITE else cMuted)
        downloadBtn.background = if (video) {
            ripple(gradient(14), 14)
        } else {
            ripple(shape(cField, 14), 14)
        }
    }

    // ---------- التحميل ----------

    private fun cleanTitle(t: String): String {
        val r = Regex("\\s*[-|–]\\s*(YouTube|Facebook|Instagram|TikTok|X)\\s*$", RegexOption.IGNORE_CASE)
        val c = t.replace(r, "").trim()
        return if (c.isEmpty()) "فيديو" else c
    }

    private fun onDownloadClicked() {
        val url = web.url ?: ""
        if (!url.startsWith("http")) {
            toast("افتح صفحة فيديو الأول")
            return
        }
        if (!Core.ready) {
            toast("المحرك لسه بيتجهّز، استنى ثواني وحاول تاني")
            return
        }
        if (Core.State.running) {
            toast("في تحميل شغال دلوقتي، استنى لحد ما يخلص أو ألغيه من الإشعار")
            return
        }
        Cookies.save(this)
        val title = cleanTitle(web.title ?: "")
        if (Core.looksLikePlaylist(url)) {
            fetchThen(url) { info ->
                val urls = ArrayList<String>(info.entryUrls.take(Core.MAX_PLAYLIST))
                if (urls.isEmpty()) {
                    toast("القائمة فاضية")
                } else {
                    showChoices(
                        "📚 ${info.title} (${urls.size} فيديو)",
                        url, info.options, "", urls, true
                    )
                }
            }
        } else {
            showChoices(title, url, Core.genericOptions(), "", arrayListOf(url), false)
        }
    }

    private fun showChoices(
        title: String,
        pageUrl: String,
        options: List<QualityOption>,
        infoPath: String,
        urls: ArrayList<String>,
        sized: Boolean
    ) {
        val labels = options.map {
            val size = Core.fmtSize(it.sizeBytes)
            if (size.isEmpty()) it.label else "${it.label}   •   $size"
        }.toTypedArray()
        val b = AlertDialog.Builder(this)
            .setTitle(title)
            .setItems(labels) { _, which ->
                startJob(title, options[which], infoPath, urls)
            }
            .setNegativeButton("إلغاء", null)
        if (!sized && urls.size == 1) {
            b.setNeutralButton("📏 اعرض الأحجام") { _, _ ->
                fetchThen(pageUrl) { info ->
                    showChoices(
                        info.title, pageUrl, info.options, info.infoPath, arrayListOf(pageUrl), true
                    )
                }
            }
        }
        b.show()
    }

    private fun startJob(title: String, opt: QualityOption, infoPath: String, urls: ArrayList<String>) {
        try {
            DownloadService.start(
                this, urls, infoPath, opt.height, opt.audioOnly, false, false, title
            )
            toast("بدأ التحميل ✅ تابعه من الإشعار وكمّل تصفح")
        } catch (e: Exception) {
            Core.State.running = false
            toast("ما قدرتش أبدأ التحميل: ${e.message}")
        }
    }

    private fun fetchThen(url: String, onDone: (MediaInfo) -> Unit) {
        val token = ++fetchToken
        val pid = "info-" + System.currentTimeMillis()
        val dlg = AlertDialog.Builder(this)
            .setMessage("جاري التحليل... (ممكن ياخد لحد 20 ثانية)")
            .setCancelable(false)
            .setNegativeButton("إلغاء") { _, _ ->
                fetchToken++
                Thread { Core.cancelProcess(pid) }.start()
            }
            .create()
        dlg.show()
        loadingDialog = dlg
        Thread {
            try {
                val info = Core.fetchInfo(applicationContext, url, pid)
                runOnUiThread {
                    if (token != fetchToken || isFinishing) return@runOnUiThread
                    dlg.dismiss()
                    onDone(info)
                }
            } catch (e: Exception) {
                val m = e.message ?: ""
                runOnUiThread {
                    if (token != fetchToken || isFinishing) return@runOnUiThread
                    dlg.dismiss()
                    AlertDialog.Builder(this)
                        .setMessage("حصل خطأ: ${m.takeLast(300)}${Core.errorHint(m)}")
                        .setPositiveButton("تمام", null)
                        .show()
                }
            }
        }.start()
    }

    // ---------- دورة الحياة ----------

    override fun onPause() {
        web.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        web.onResume()
    }

    override fun onDestroy() {
        fetchToken++
        loadingDialog?.dismiss()
        (web.parent as? ViewGroup)?.removeView(web)
        web.destroy()
        super.onDestroy()
    }
}
