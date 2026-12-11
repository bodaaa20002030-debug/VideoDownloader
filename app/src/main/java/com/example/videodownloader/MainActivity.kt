package com.example.videodownloader

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var linkBox: EditText
    private lateinit var analyzeButton: TextView
    private lateinit var previewCard: LinearLayout
    private lateinit var thumbView: ImageView
    private lateinit var titleView: TextView
    private lateinit var metaView: TextView
    private lateinit var previewButton: TextView
    private lateinit var qualityCard: LinearLayout
    private lateinit var qualityList: LinearLayout
    private lateinit var extrasCard: LinearLayout
    private lateinit var subsSwitch: Switch
    private lateinit var fastSwitch: Switch
    private lateinit var downloadButton: TextView
    private lateinit var activeCard: LinearLayout
    private lateinit var activeTitle: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var cancelButton: TextView
    private lateinit var status: TextView
    private lateinit var updateButton: TextView
    private lateinit var historyTitle: TextView
    private lateinit var historyBox: LinearLayout

    @Volatile private var busy = false
    private var loadingFull = false
    private var analysisToken = 0
    private var infoProcessId = ""
    private var currentInfo: MediaInfo? = null
    private var currentLink = ""
    private var selectedQuality = 0
    private var pendingAnalyze = false

    private val cBg = Color.parseColor("#0F1220")
    private val cCard = Color.parseColor("#1A1F36")
    private val cField = Color.parseColor("#252B48")
    private val cAccent1 = Color.parseColor("#7C4DFF")
    private val cAccent2 = Color.parseColor("#00B8D9")
    private val cMuted = Color.parseColor("#9AA3C0")
    private val cOk = Color.parseColor("#2ECC71")
    private val cError = Color.parseColor("#FF6B6B")

    // ---------- أدوات التصميم ----------

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun params(top: Int = 12): LinearLayout.LayoutParams {
        val p = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        p.topMargin = dp(top)
        return p
    }

    private fun shape(color: Int, radiusDp: Int): GradientDrawable {
        val d = GradientDrawable()
        d.setColor(color)
        d.cornerRadius = dp(radiusDp).toFloat()
        return d
    }

    private fun gradientShape(radiusDp: Int): GradientDrawable {
        val d = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(cAccent1, cAccent2)
        )
        d.cornerRadius = dp(radiusDp).toFloat()
        return d
    }

    private fun withRipple(content: GradientDrawable, radiusDp: Int): RippleDrawable {
        val mask = shape(Color.BLACK, radiusDp)
        return RippleDrawable(ColorStateList.valueOf(Color.parseColor("#33FFFFFF")), content, mask)
    }

    private fun makeCard(): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.background = shape(cCard, 20)
        c.setPadding(dp(16), dp(16), dp(16), dp(16))
        return c
    }

    private fun makeLabel(text: String): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = 13f
        t.setTextColor(cMuted)
        t.setTypeface(null, Typeface.BOLD)
        return t
    }

    private fun makeButton(text: String, filled: Boolean): TextView {
        val b = TextView(this)
        b.text = text
        b.textSize = if (filled) 18f else 14f
        b.setTextColor(if (filled) Color.WHITE else cMuted)
        b.gravity = Gravity.CENTER
        b.setTypeface(null, if (filled) Typeface.BOLD else Typeface.NORMAL)
        val vPad = if (filled) 16 else 12
        b.setPadding(dp(12), dp(vPad), dp(12), dp(vPad))
        b.isClickable = true
        b.background = if (filled) {
            withRipple(gradientShape(16), 16)
        } else {
            withRipple(shape(cField, 12), 12)
        }
        return b
    }

    private fun setEnabledUi(v: View, enabled: Boolean) {
        v.isEnabled = enabled
        v.alpha = if (enabled) 1f else 0.5f
    }

    private fun showStatus(msg: String, color: Int = cMuted) {
        status.text = msg
        status.setTextColor(color)
    }

    private fun refreshButtons() {
        val idle = Core.ready && !busy && !Core.State.running
        setEnabledUi(analyzeButton, idle)
        setEnabledUi(updateButton, idle && !loadingFull)
        setEnabledUi(downloadButton, idle && currentInfo != null)
        fastSwitch.isEnabled = Core.aria2Ready
        fastSwitch.alpha = if (Core.aria2Ready) 1f else 0.5f
    }

    // ---------- دورة الحياة ----------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
        Tiles.attach(this)
        askNotificationPermission()
        val shared = sharedLink(intent)
        if (shared != null) {
            linkBox.setText(shared)
            pendingAnalyze = true
        }
        prepareEngine()
    }

    override fun onStart() {
        super.onStart()
        Core.State.listener = { renderProgress() }
        renderProgress()
        renderHistory()
    }

    override fun onStop() {
        super.onStop()
        Core.State.listener = null
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2
            )
        }
    }

    // ---------- بناء الشاشة ----------

    private fun buildScreen() {
        window.statusBarColor = cBg
        window.navigationBarColor = cBg

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(20), dp(36), dp(20), dp(24))
        root.layoutDirection = View.LAYOUT_DIRECTION_RTL

        val title = TextView(this)
        title.text = "تحميل الفيديوهات"
        title.textSize = 28f
        title.setTextColor(Color.WHITE)
        title.setTypeface(null, Typeface.BOLD)
        root.addView(title, params(0))

        val subtitle = TextView(this)
        subtitle.text = "الصق الرابط، شوف الجودات وأحجامها، وحمّل"
        subtitle.textSize = 15f
        subtitle.setTextColor(cMuted)
        root.addView(subtitle, params(4))

        // كارت الرابط
        val linkCard = makeCard()
        linkCard.addView(makeLabel("رابط الفيديو أو قائمة التشغيل"), params(0))

        linkBox = EditText(this)
        linkBox.hint = "https://..."
        linkBox.setHintTextColor(Color.parseColor("#6B7494"))
        linkBox.setTextColor(Color.WHITE)
        linkBox.textSize = 15f
        linkBox.isSingleLine = true
        linkBox.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        linkBox.background = shape(cField, 14)
        linkBox.setPadding(dp(14), dp(14), dp(14), dp(14))
        linkBox.textDirection = View.TEXT_DIRECTION_LTR
        linkBox.gravity = Gravity.LEFT or Gravity.CENTER_VERTICAL
        linkCard.addView(linkBox, params(8))

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val pasteBtn = makeButton("📋 لصق", false)
        val clearBtn = makeButton("✖ مسح", false)
        pasteBtn.setOnClickListener {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = cm.primaryClip
            val text = if (clip != null && clip.itemCount > 0) {
                clip.getItemAt(0).coerceToText(this).toString()
            } else ""
            if (text.isBlank()) {
                Toast.makeText(this, "الحافظة فاضية", Toast.LENGTH_SHORT).show()
            } else {
                linkBox.setText(extractLink(text))
                analyze()
            }
        }
        clearBtn.setOnClickListener { linkBox.setText("") }
        val lp1 = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        lp1.marginEnd = dp(6)
        val lp2 = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        lp2.marginStart = dp(6)
        row.addView(pasteBtn, lp1)
        row.addView(clearBtn, lp2)
        linkCard.addView(row, params(10))

        analyzeButton = makeButton("🔍 تحليل الرابط", true)
        analyzeButton.setOnClickListener { analyze() }
        linkCard.addView(analyzeButton, params(12))
        root.addView(linkCard, params(24))

        // كارت المعاينة
        previewCard = makeCard()
        thumbView = ImageView(this)
        thumbView.scaleType = ImageView.ScaleType.CENTER_CROP
        thumbView.background = shape(cField, 14)
        thumbView.clipToOutline = true
        thumbView.outlineProvider = ViewOutlineProvider.BACKGROUND
        previewCard.addView(
            thumbView,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(190))
        )
        titleView = TextView(this)
        titleView.textSize = 17f
        titleView.setTextColor(Color.WHITE)
        titleView.setTypeface(null, Typeface.BOLD)
        titleView.maxLines = 3
        titleView.ellipsize = TextUtils.TruncateAt.END
        previewCard.addView(titleView, params(12))
        metaView = TextView(this)
        metaView.textSize = 14f
        metaView.setTextColor(cMuted)
        previewCard.addView(metaView, params(4))
        previewButton = makeButton("▶ شغّل معاينة قبل التحميل", false)
        previewButton.setOnClickListener { playPreview() }
        previewButton.visibility = View.GONE
        previewCard.addView(previewButton, params(12))
        previewCard.visibility = View.GONE
        root.addView(previewCard, params(16))

        // كارت الجودة
        qualityCard = makeCard()
        qualityCard.addView(makeLabel("اختار الجودة (الأحجام تقريبية)"), params(0))
        qualityList = LinearLayout(this)
        qualityList.orientation = LinearLayout.VERTICAL
        qualityCard.addView(qualityList, params(0))
        qualityCard.visibility = View.GONE
        root.addView(qualityCard, params(16))

        // كارت الخيارات
        extrasCard = makeCard()
        subsSwitch = Switch(this)
        subsSwitch.text = "تحميل الترجمة (عربي / إنجليزي) ودمجها في الفيديو"
        subsSwitch.setTextColor(Color.WHITE)
        subsSwitch.textSize = 15f
        subsSwitch.setPadding(dp(4), dp(8), dp(4), dp(8))
        extrasCard.addView(subsSwitch, params(0))
        fastSwitch = Switch(this)
        fastSwitch.text = "وضع التسريع (aria2c)"
        fastSwitch.setTextColor(Color.WHITE)
        fastSwitch.textSize = 15f
        fastSwitch.setPadding(dp(4), dp(8), dp(4), dp(8))
        extrasCard.addView(fastSwitch, params(4))
        extrasCard.visibility = View.GONE
        root.addView(extrasCard, params(16))

        // زرار التحميل
        downloadButton = makeButton("تحميل  ⬇", true)
        downloadButton.setOnClickListener { startDownload() }
        downloadButton.visibility = View.GONE
        root.addView(downloadButton, params(20))

        // كارت التحميل الجاري
        activeCard = makeCard()
        activeTitle = TextView(this)
        activeTitle.textSize = 15f
        activeTitle.setTextColor(Color.WHITE)
        activeCard.addView(activeTitle, params(0))
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        progressBar.max = 100
        progressBar.progressTintList = ColorStateList.valueOf(cAccent2)
        progressBar.progressBackgroundTintList = ColorStateList.valueOf(cField)
        val pbp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(8))
        pbp.topMargin = dp(12)
        activeCard.addView(progressBar, pbp)
        cancelButton = makeButton("✖ إلغاء التحميل", false)
        cancelButton.setOnClickListener {
            Thread { Core.cancelCurrent() }.start()
            showStatus("جاري الإلغاء...")
        }
        activeCard.addView(cancelButton, params(12))
        activeCard.visibility = View.GONE
        root.addView(activeCard, params(16))

        // الحالة
        status = TextView(this)
        status.textSize = 15f
        status.setTextColor(cMuted)
        status.gravity = Gravity.CENTER
        status.setTextIsSelectable(true)
        status.setPadding(dp(8), dp(8), dp(8), dp(8))
        root.addView(status, params(12))

        // زرار التحديث
        updateButton = makeButton("🔄 تحديث محرك التحميل", false)
        updateButton.setOnClickListener { updateEngine() }
        root.addView(updateButton, params(16))

        // السجل
        historyTitle = TextView(this)
        historyTitle.text = "التحميلات السابقة"
        historyTitle.textSize = 20f
        historyTitle.setTextColor(Color.WHITE)
        historyTitle.setTypeface(null, Typeface.BOLD)
        historyTitle.visibility = View.GONE
        root.addView(historyTitle, params(32))
        historyBox = LinearLayout(this)
        historyBox.orientation = LinearLayout.VERTICAL
        root.addView(historyBox, params(0))

        val note = TextView(this)
        note.text = "استخدم التطبيق لتحميل المحتوى المسموح لك بتحميله فقط"
        note.textSize = 12f
        note.setTextColor(Color.parseColor("#6B7494"))
        note.gravity = Gravity.CENTER
        root.addView(note, params(28))

        val scroll = ScrollView(this)
        scroll.setBackgroundColor(cBg)
        scroll.isFillViewport = true
        scroll.addView(root)
        setContentView(scroll)
    }

    // ---------- الروابط ----------

    private fun extractLink(text: String): String {
        val m = Regex("https?://\\S+").find(text)
        return m?.value ?: text.trim()
    }

    private fun sharedLink(i: Intent?): String? {
        if (i != null && i.action == Intent.ACTION_SEND) {
            val text = i.getStringExtra(Intent.EXTRA_TEXT)
            if (!text.isNullOrBlank()) return extractLink(text)
        }
        return null
    }

    // ---------- المحرك ----------

    private fun prepareEngine() {
        refreshButtons()
        if (Core.ready) {
            engineReady(null)
            return
        }
        showStatus("جاري تجهيز التطبيق... (أول مرة بياخد ثواني)")
        busy = true
        Thread {
            var note: String? = null
            try {
                Core.init(application)
                if (Core.updateAgeHours(this) > 12) {
                    runOnUiThread { showStatus("جاري تحديث محرك التحميل...") }
                    try {
                        Core.update(this)
                    } catch (e: Exception) {
                        note = "ما قدرتش أحدّث المحرك (هكمل بالنسخة الحالية)"
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    busy = false
                    showStatus("فشل التجهيز: ${e.message}", cError)
                    refreshButtons()
                }
                return@Thread
            }
            runOnUiThread {
                busy = false
                engineReady(note)
            }
        }.start()
    }

    private fun engineReady(note: String?) {
        refreshButtons()
        showStatus(note ?: "جاهز. الصق الرابط واضغط تحليل", if (note == null) cMuted else cError)
        if (pendingAnalyze) {
            pendingAnalyze = false
            analyze()
        }
        renderProgress()
    }

    private fun updateEngine() {
        if (!Core.ready || busy || Core.State.running || loadingFull) return
        busy = true
        refreshButtons()
        showStatus("جاري تحديث محرك التحميل... استنى ثواني")
        Thread {
            var msg = ""
            var ok = true
            try {
                Core.update(this)
                msg = "المحرك جاهز ومحدّث ✅"
            } catch (e: Exception) {
                ok = false
                msg = "ما قدرتش أحدّث المحرك: ${e.message?.take(200)}\nتأكد من الإنترنت وجرّب تاني"
            }
            runOnUiThread {
                busy = false
                showStatus(msg, if (ok) cOk else cError)
                refreshButtons()
            }
        }.start()
    }

    // ---------- التحليل والمعاينة ----------

    private fun hidePreview() {
        currentInfo = null
        previewCard.visibility = View.GONE
        previewButton.visibility = View.GONE
        qualityCard.visibility = View.GONE
        extrasCard.visibility = View.GONE
        downloadButton.visibility = View.GONE
        thumbView.setImageDrawable(null)
        thumbView.visibility = View.GONE
    }

    private fun cancelAnalysis() {
        if (!loadingFull) return
        loadingFull = false
        analysisToken++
        val pid = infoProcessId
        if (pid.isNotEmpty()) {
            Thread { Core.cancelProcess(pid) }.start()
        }
    }

    private fun analyze() {
        if (!Core.ready || busy || Core.State.running) return
        val link = extractLink(linkBox.text.toString())
        if (!link.startsWith("http")) {
            showStatus("اكتب أو الصق رابط صحيح الأول", cError)
            return
        }

        cancelAnalysis()
        val token = ++analysisToken
        loadingFull = true
        hidePreview()
        refreshButtons()
        showStatus("جاري تحليل الرابط...")
        val pid = "info-" + System.currentTimeMillis()
        infoProcessId = pid

        // المرحلة الأولى: معاينة سريعة (اسم + صورة)
        if (!Core.looksLikePlaylist(link)) {
            Thread {
                val q = Core.quickInfo(link)
                if (q != null) {
                    val bmp = if (q.thumbnail.isNotEmpty()) Core.loadBitmap(q.thumbnail) else null
                    runOnUiThread {
                        if (token == analysisToken && loadingFull && currentInfo == null) {
                            showQuick(q, bmp, link)
                        }
                    }
                }
            }.start()
        }

        // المرحلة التانية: التحليل الكامل (الجودات الحقيقية)
        Thread {
            try {
                val info = Core.fetchInfo(applicationContext, link, pid)
                runOnUiThread {
                    if (token != analysisToken) return@runOnUiThread
                    loadingFull = false
                    showFull(info, link)
                    refreshButtons()
                }
            } catch (e: Exception) {
                val m = e.message ?: ""
                runOnUiThread {
                    if (token != analysisToken) return@runOnUiThread
                    loadingFull = false
                    if (currentInfo != null) {
                        showStatus("ما قدرتش أجيب الأحجام الحقيقية، تقدر تحمّل بالجودات العامة")
                    } else {
                        showStatus("حصل خطأ: ${m.takeLast(300)}${Core.errorHint(m)}", cError)
                    }
                    refreshButtons()
                }
            }
        }.start()
    }

    private fun showQuick(q: QuickInfo, bmp: Bitmap?, link: String) {
        val info = MediaInfo(
            q.title, q.uploader, 0, q.thumbnail, false, 0,
            emptyList(), Core.genericOptions(), ""
        )
        displayInfo(info, bmp, link)
        showStatus("تقدر تبدأ التحميل دلوقتي، أو استنى لحد ما تظهر الأحجام الحقيقية ⏳")
        refreshButtons()
    }

    private fun showFull(info: MediaInfo, link: String) {
        displayInfo(info, null, link)
        if (thumbView.drawable == null && info.thumbnail.isNotEmpty()) {
            val token = analysisToken
            Thread {
                val b = Core.loadBitmap(info.thumbnail)
                if (b != null) {
                    runOnUiThread {
                        if (token == analysisToken) {
                            thumbView.setImageBitmap(b)
                            thumbView.visibility = View.VISIBLE
                        }
                    }
                }
            }.start()
        }
        showStatus("اختار الجودة واضغط تحميل")
    }

    private fun displayInfo(info: MediaInfo, bmp: Bitmap?, link: String) {
        val prev = currentInfo?.options?.getOrNull(selectedQuality)
        currentInfo = info
        currentLink = link

        titleView.text = if (info.isPlaylist) "📚 ${info.title}" else info.title
        val meta = StringBuilder()
        if (info.isPlaylist) {
            meta.append("${info.playlistTotal} فيديو")
            if (info.playlistTotal > Core.MAX_PLAYLIST) {
                meta.append(" (هينزّل أول ${Core.MAX_PLAYLIST})")
            }
        } else {
            if (info.uploader.isNotEmpty()) meta.append(info.uploader)
            if (info.durationSec > 0) {
                if (meta.isNotEmpty()) meta.append("  •  ")
                meta.append(Core.fmtDuration(info.durationSec))
            }
        }
        metaView.text = meta.toString()

        if (bmp != null) {
            thumbView.setImageBitmap(bmp)
            thumbView.visibility = View.VISIBLE
        } else {
            thumbView.visibility = if (thumbView.drawable != null) View.VISIBLE else View.GONE
        }

        // زرار المعاينة بيظهر بس لما نكون جبنا معلومات الفيديو الكاملة
        previewButton.visibility =
            if (!info.isPlaylist && info.infoPath.isNotEmpty()) View.VISIBLE else View.GONE

        // نحافظ على الجودة اللي اختارها لو لسه موجودة، وإلا نختار 720p أو أقل
        var idx = -1
        if (prev != null) {
            idx = info.options.indexOfFirst {
                it.audioOnly == prev.audioOnly && it.height == prev.height
            }
        }
        if (idx < 0) {
            idx = info.options.indexOfFirst { !it.audioOnly && it.height in 1..720 }
        }
        selectedQuality = if (idx >= 0) idx else 0
        rebuildQualityRows()

        previewCard.visibility = View.VISIBLE
        qualityCard.visibility = View.VISIBLE
        extrasCard.visibility = View.VISIBLE
        downloadButton.visibility = View.VISIBLE
        downloadButton.text = if (info.isPlaylist) {
            "تحميل ${minOf(info.entryUrls.size, Core.MAX_PLAYLIST)} فيديو  ⬇"
        } else {
            "تحميل  ⬇"
        }
    }

    private fun playPreview() {
        val info = currentInfo ?: return
        if (info.infoPath.isEmpty()) return
        showStatus("جاري تجهيز المعاينة...")
        Thread {
            val src = Preview.pick(info.infoPath)
            runOnUiThread {
                if (src == null) {
                    showStatus("المعاينة مش متاحة للفيديو ده. حمّله وشغّله من السجل", cError)
                } else {
                    showStatus("المعاينة بتستهلك من باقة الإنترنت زي أي مشاهدة")
                    val i = Intent(this, PlayerActivity::class.java)
                    i.data = Uri.parse(src.url)
                    i.putExtra("title", info.title)
                    val hb = Bundle()
                    for ((k, v) in src.headers) hb.putString(k, v)
                    i.putExtra("headers", hb)
                    startActivity(i)
                }
            }
        }.start()
    }

    private fun rebuildQualityRows() {
        qualityList.removeAllViews()
        val info = currentInfo ?: return
        for (i in info.options.indices) {
            val o = info.options[i]
            val size = Core.fmtSize(o.sizeBytes)
            val row = TextView(this)
            row.text = if (size.isEmpty()) o.label else "${o.label}   •   $size"
            row.textSize = 16f
            row.gravity = Gravity.CENTER_VERTICAL or Gravity.START
            row.setPadding(dp(16), dp(14), dp(16), dp(14))
            row.isClickable = true
            val sel = i == selectedQuality
            row.setTextColor(if (sel) Color.WHITE else cMuted)
            row.background = if (sel) gradientShape(12) else shape(cField, 12)
            row.setOnClickListener {
                selectedQuality = i
                rebuildQualityRows()
            }
            qualityList.addView(row, params(8))
        }
    }

    // ---------- التحميل ----------

    private fun startDownload() {
        val info = currentInfo ?: return
        if (!Core.ready || Core.State.running || busy) return

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(
                this, Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this, arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 1
            )
            showStatus("اسمح بالصلاحية وبعدين اضغط تحميل تاني")
            return
        }

        if (selectedQuality !in info.options.indices) selectedQuality = 0
        val opt = info.options[selectedQuality]
        val urls = ArrayList<String>()
        if (info.isPlaylist) {
            urls.addAll(info.entryUrls.take(Core.MAX_PLAYLIST))
        } else {
            urls.add(currentLink)
        }
        if (urls.isEmpty()) {
            showStatus("القائمة فاضية", cError)
            return
        }

        // لو التحليل الكامل لسه شغال، بنوقفه ونبدأ التحميل على طول
        cancelAnalysis()

        try {
            DownloadService.start(
                this,
                urls,
                info.infoPath,
                opt.height,
                opt.audioOnly,
                subsSwitch.isChecked,
                fastSwitch.isChecked && Core.aria2Ready,
                if (info.isPlaylist) "قائمة تشغيل" else info.title
            )
            renderProgress()
        } catch (e: Exception) {
            Core.State.running = false
            showStatus("ما قدرتش أبدأ التحميل: ${e.message}", cError)
            refreshButtons()
        }
    }

    private fun renderProgress() {
        val st = Core.State
        if (st.running) {
            activeCard.visibility = View.VISIBLE
            val head = if (st.total > 1) "${st.title} (${st.index}/${st.total})" else st.title
            activeTitle.text = head + "\n" + st.stageText()
            progressBar.isIndeterminate = st.indeterminate
            if (!st.indeterminate) progressBar.progress = st.progress
            showStatus("التحميل شغال في الخلفية، تقدر تقفل الشاشة أو تخرج من التطبيق")
        } else {
            activeCard.visibility = View.GONE
            if (st.message.isNotEmpty()) {
                showStatus(st.message, if (st.messageOk) cOk else cError)
                st.message = ""
                renderHistory()
            }
        }
        refreshButtons()
    }

    // ---------- السجل ----------

    private fun renderHistory() {
        historyBox.removeAllViews()
        val items = Core.loadHistory(this)
        historyTitle.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
        for (item in items) {
            historyBox.addView(historyRow(item), params(10))
        }
    }

    private fun historyRow(item: HistoryItem): View {
        val card = makeCard()
        val t = TextView(this)
        t.text = (if (item.isAudio) "🎵 " else "🎬 ") + item.title
        t.textSize = 15f
        t.setTextColor(Color.WHITE)
        t.maxLines = 2
        t.ellipsize = TextUtils.TruncateAt.END
        card.addView(t, params(0))

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val play = makeButton("▶ تشغيل", false)
        val share = makeButton("↗ مشاركة", false)
        val del = makeButton("🗑 حذف", false)

        play.setOnClickListener {
            if (item.uri.isEmpty()) {
                Toast.makeText(this, "الملف مش متاح", Toast.LENGTH_SHORT).show()
            } else {
                val i = Intent(this, PlayerActivity::class.java)
                i.data = Uri.parse(item.uri)
                i.putExtra("title", item.title)
                startActivity(i)
            }
        }
        share.setOnClickListener {
            if (item.uri.isEmpty()) {
                Toast.makeText(this, "الملف مش متاح", Toast.LENGTH_SHORT).show()
            } else {
                val s = Intent(Intent.ACTION_SEND)
                s.type = if (item.mime.isEmpty()) "video/*" else item.mime
                s.putExtra(Intent.EXTRA_STREAM, Uri.parse(item.uri))
                s.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                startActivity(Intent.createChooser(s, "مشاركة"))
            }
        }
        del.setOnClickListener {
            AlertDialog.Builder(this)
                .setMessage("تحذف الملف ده نهائياً من الهاتف؟")
                .setPositiveButton("حذف") { _, _ ->
                    Core.deleteMedia(this, item.uri)
                    Core.removeHistory(this, item.uri)
                    renderHistory()
                }
                .setNegativeButton("إلغاء", null)
                .show()
        }

        val a = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        a.marginEnd = dp(4)
        val b = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        b.marginStart = dp(4)
        b.marginEnd = dp(4)
        val c = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        c.marginStart = dp(4)
        row.addView(play, a)
        row.addView(share, b)
        row.addView(del, c)
        card.addView(row, params(10))
        return card
    }
}
