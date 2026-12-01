package com.example.videodownloader

import android.Manifest
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.webkit.MimeTypeMap
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var linkBox: EditText
    private lateinit var downloadButton: TextView
    private lateinit var updateButton: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var status: TextView
    private val chips = mutableListOf<TextView>()

    @Volatile private var ready = false
    @Volatile private var busy = false
    private var selectedQuality = 0

    private val cBg = Color.parseColor("#0F1220")
    private val cCard = Color.parseColor("#1A1F36")
    private val cField = Color.parseColor("#252B48")
    private val cAccent1 = Color.parseColor("#7C4DFF")
    private val cAccent2 = Color.parseColor("#00B8D9")
    private val cMuted = Color.parseColor("#9AA3C0")
    private val cOk = Color.parseColor("#2ECC71")
    private val cError = Color.parseColor("#FF6B6B")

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
        return RippleDrawable(
            ColorStateList.valueOf(Color.parseColor("#33FFFFFF")),
            content,
            mask
        )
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
        b.setPadding(dp(16), dp(vPad), dp(16), dp(vPad))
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

    private fun refreshChips() {
        for (i in chips.indices) {
            val selected = i == selectedQuality
            chips[i].setTextColor(if (selected) Color.WHITE else cMuted)
            chips[i].background = if (selected) gradientShape(12) else shape(cField, 12)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
        handleSharedLink(intent)
        prepareEngine()
    }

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
        subtitle.text = "الصق الرابط واختار الجودة، والباقي علينا"
        subtitle.textSize = 15f
        subtitle.setTextColor(cMuted)
        root.addView(subtitle, params(4))

        // كارت الرابط
        val linkCard = makeCard()
        linkCard.addView(makeLabel("رابط الفيديو"), params(0))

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

        root.addView(linkCard, params(24))

        // كارت الجودة
        val qualityCard = makeCard()
        qualityCard.addView(makeLabel("الجودة"), params(0))
        val chipRow = LinearLayout(this)
        chipRow.orientation = LinearLayout.HORIZONTAL
        val names = listOf("أفضل جودة", "720p", "480p", "MP3")
        for (i in names.indices) {
            val chip = TextView(this)
            chip.text = names[i]
            chip.textSize = 14f
            chip.gravity = Gravity.CENTER
            chip.setPadding(dp(4), dp(12), dp(4), dp(12))
            chip.isClickable = true
            chip.setOnClickListener {
                selectedQuality = i
                refreshChips()
            }
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            lp.marginStart = dp(4)
            lp.marginEnd = dp(4)
            chipRow.addView(chip, lp)
            chips.add(chip)
        }
        refreshChips()
        qualityCard.addView(chipRow, params(10))
        root.addView(qualityCard, params(16))

        // زرار التحميل
        downloadButton = makeButton("تحميل  ⬇", true)
        downloadButton.setOnClickListener { startDownload() }
        root.addView(downloadButton, params(20))

        // شريط التقدم
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        progressBar.max = 100
        progressBar.progressTintList = ColorStateList.valueOf(cAccent2)
        progressBar.progressBackgroundTintList = ColorStateList.valueOf(cField)
        progressBar.visibility = View.GONE
        val pbp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(8)
        )
        pbp.topMargin = dp(16)
        root.addView(progressBar, pbp)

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
        root.addView(updateButton, params(20))

        val note = TextView(this)
        note.text = "استخدم التطبيق لتحميل المحتوى المسموح لك بتحميله فقط"
        note.textSize = 12f
        note.setTextColor(Color.parseColor("#6B7494"))
        note.gravity = Gravity.CENTER
        root.addView(note, params(24))

        val scroll = ScrollView(this)
        scroll.setBackgroundColor(cBg)
        scroll.isFillViewport = true
        scroll.addView(root)
        setContentView(scroll)
    }

    private fun extractLink(text: String): String {
        val m = Regex("https?://\\S+").find(text)
        return m?.value ?: text.trim()
    }

    private fun handleSharedLink(i: Intent?) {
        if (i != null && i.action == Intent.ACTION_SEND) {
            val text = i.getStringExtra(Intent.EXTRA_TEXT)
            if (!text.isNullOrBlank()) {
                linkBox.setText(extractLink(text))
            }
        }
    }

    private fun prepareEngine() {
        showStatus("جاري تجهيز التطبيق... (أول مرة بياخد ثواني)")
        setEnabledUi(downloadButton, false)
        setEnabledUi(updateButton, false)
        Thread {
            try {
                YoutubeDL.getInstance().init(application)
                FFmpeg.getInstance().init(application)
                ready = true
                runOnUiThread { updateEngine() }
            } catch (e: Exception) {
                runOnUiThread { showStatus("فشل التجهيز: ${e.message}", cError) }
            }
        }.start()
    }

    private fun updateEngine() {
        if (!ready || busy) return
        busy = true
        setEnabledUi(downloadButton, false)
        setEnabledUi(updateButton, false)
        showStatus("جاري تحديث محرك التحميل... استنى ثواني")
        Thread {
            var msg = ""
            var ok = true
            try {
                YoutubeDL.getInstance().updateYoutubeDL(applicationContext)
                msg = "المحرك جاهز ومحدّث ✅\nالصق الرابط واضغط تحميل"
            } catch (e: Exception) {
                ok = false
                msg = "ما قدرتش أحدّث المحرك: ${e.message?.take(200)}\nتأكد من الإنترنت وجرّب زرار التحديث تاني"
            } finally {
                busy = false
            }
            runOnUiThread {
                showStatus(msg, if (ok) cOk else cError)
                setEnabledUi(downloadButton, true)
                setEnabledUi(updateButton, true)
            }
        }.start()
    }

    private fun videoFormat(maxHeight: Int?): String {
        val h = if (maxHeight != null) "[height<=$maxHeight]" else ""
        return "bv*$h[ext=mp4]+ba[ext=m4a]/b$h[ext=mp4]/bv*$h+ba/b$h/b"
    }

    private fun startDownload() {
        if (!ready || busy) return

        val link = extractLink(linkBox.text.toString())
        if (!link.startsWith("http")) {
            showStatus("اكتب أو الصق رابط صحيح الأول", cError)
            return
        }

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

        val choice = selectedQuality
        busy = true
        setEnabledUi(downloadButton, false)
        setEnabledUi(updateButton, false)
        progressBar.progress = 0
        progressBar.visibility = View.VISIBLE
        showStatus("جاري التحميل...")

        val workDir = File(getExternalFilesDir(null) ?: filesDir, "downloads")
        workDir.deleteRecursively()
        workDir.mkdirs()

        Thread {
            try {
                val request = YoutubeDLRequest(link)
                request.addOption("-o", workDir.absolutePath + "/%(title).80s.%(ext)s")
                request.addOption("--no-playlist")
                when (choice) {
                    0 -> {
                        request.addOption("-f", videoFormat(null))
                        request.addOption("--merge-output-format", "mp4")
                    }
                    1 -> {
                        request.addOption("-f", videoFormat(720))
                        request.addOption("--merge-output-format", "mp4")
                    }
                    2 -> {
                        request.addOption("-f", videoFormat(480))
                        request.addOption("--merge-output-format", "mp4")
                    }
                    else -> {
                        request.addOption("-f", "ba/b")
                        request.addOption("-x")
                        request.addOption("--audio-format", "mp3")
                    }
                }

                YoutubeDL.getInstance().execute(request, null) { progress, _, _ ->
                    val p = progress.toInt().coerceIn(0, 100)
                    runOnUiThread {
                        progressBar.progress = p
                        showStatus("جاري التحميل... $p%")
                    }
                }

                val file = workDir.listFiles()
                    ?.filter {
                        it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl")
                    }
                    ?.maxByOrNull { it.lastModified() }
                    ?: throw Exception("مفيش ملف اتحمّل")

                runOnUiThread { showStatus("جاري الحفظ في المعرض...") }
                val where = saveToGallery(file)

                runOnUiThread {
                    progressBar.progress = 100
                    showStatus("تم التحميل ✅\n${file.name}\nمكانه: $where", cOk)
                }
            } catch (e: Exception) {
                val m = e.message ?: ""
                val hint = when {
                    m.contains("Precondition") || m.contains("HTTP Error 400") ||
                        m.contains("JavaScript") ->
                        "\n\nجرّب زرار «تحديث محرك التحميل» وبعدين حاول تاني"
                    m.contains("Sign in") || m.contains("not a bot") ->
                        "\n\nيوتيوب طلب تأكيد إنك مش روبوت. جرّب تغيّر الشبكة (واي فاي أو بيانات) أو حاول بعد شوية"
                    else -> ""
                }
                runOnUiThread {
                    showStatus("حصل خطأ: ${m.takeLast(300)}$hint", cError)
                }
            } finally {
                busy = false
                runOnUiThread {
                    setEnabledUi(downloadButton, true)
                    setEnabledUi(updateButton, true)
                }
            }
        }.start()
    }

    private fun saveToGallery(file: File): String {
        val ext = file.extension.lowercase()
        val isAudio = ext in listOf("mp3", "m4a", "opus", "aac", "ogg", "wav")
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: (if (isAudio) "audio/mpeg" else "video/mp4")
        val folder = if (isAudio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues()
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
            values.put(MediaStore.MediaColumns.MIME_TYPE, mime)
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, "$folder/VideoDownloader")
            val collection = if (isAudio) {
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
            val uri = contentResolver.insert(collection, values)
                ?: throw Exception("ما قدرتش أحفظ الملف")
            contentResolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
            }
        } else {
            val dir = File(Environment.getExternalStoragePublicDirectory(folder), "VideoDownloader")
            dir.mkdirs()
            val target = File(dir, file.name)
            file.copyTo(target, overwrite = true)
            MediaScannerConnection.scanFile(this, arrayOf(target.absolutePath), null, null)
        }
        return "$folder/VideoDownloader"
    }
}
