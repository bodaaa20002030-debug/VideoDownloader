package com.example.videodownloader

import android.Manifest
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.webkit.MimeTypeMap
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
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
    private lateinit var qualitySpinner: Spinner
    private lateinit var downloadButton: Button
    private lateinit var updateButton: Button
    private lateinit var progressBar: ProgressBar
    private lateinit var status: TextView

    @Volatile private var ready = false
    @Volatile private var busy = false

    private val qualityNames = listOf("أفضل جودة", "720p", "480p", "صوت فقط (MP3)")

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun params(top: Int = 12): LinearLayout.LayoutParams {
        val p = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        p.topMargin = dp(top)
        return p
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
        handleSharedLink(intent)
        prepareEngine()
    }

    private fun buildScreen() {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(20), dp(20), dp(20), dp(20))

        val title = TextView(this)
        title.text = "تحميل الفيديوهات"
        title.textSize = 26f
        title.gravity = Gravity.CENTER
        root.addView(title, params(0))

        linkBox = EditText(this)
        linkBox.hint = "الصق رابط الفيديو هنا"
        linkBox.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        root.addView(linkBox, params(20))

        val pasteButton = Button(this)
        pasteButton.text = "لصق من الحافظة"
        pasteButton.setOnClickListener {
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
        root.addView(pasteButton, params(8))

        qualitySpinner = Spinner(this)
        qualitySpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            qualityNames
        )
        root.addView(qualitySpinner, params(16))

        downloadButton = Button(this)
        downloadButton.text = "تحميل"
        downloadButton.setOnClickListener { startDownload() }
        root.addView(downloadButton, params(16))

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        progressBar.max = 100
        progressBar.visibility = View.GONE
        root.addView(progressBar, params(16))

        status = TextView(this)
        status.textSize = 16f
        status.gravity = Gravity.CENTER
        status.setTextIsSelectable(true)
        root.addView(status, params(16))

        updateButton = Button(this)
        updateButton.text = "تحديث محرك التحميل"
        updateButton.setOnClickListener { updateEngine() }
        root.addView(updateButton, params(24))

        val scroll = ScrollView(this)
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
        status.text = "جاري تجهيز التطبيق... (أول مرة بياخد ثواني)"
        downloadButton.isEnabled = false
        updateButton.isEnabled = false
        Thread {
            try {
                YoutubeDL.getInstance().init(application)
                FFmpeg.getInstance().init(application)
                ready = true
                runOnUiThread { updateEngine() }
            } catch (e: Exception) {
                runOnUiThread { status.text = "فشل التجهيز: ${e.message}" }
            }
        }.start()
    }

    private fun updateEngine() {
        if (!ready || busy) return
        busy = true
        downloadButton.isEnabled = false
        updateButton.isEnabled = false
        status.text = "جاري تحديث محرك التحميل... استنى ثواني"
        Thread {
            var msg = ""
            try {
                YoutubeDL.getInstance().updateYoutubeDL(applicationContext)
                msg = "المحرك جاهز ومحدّث ✅\nالصق الرابط واضغط تحميل"
            } catch (e: Exception) {
                msg = "ما قدرتش أحدّث المحرك: ${e.message?.take(200)}\nتأكد من الإنترنت وجرّب زرار التحديث تاني"
            } finally {
                busy = false
            }
            runOnUiThread {
                status.text = msg
                downloadButton.isEnabled = true
                updateButton.isEnabled = true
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
            status.text = "اكتب أو الصق رابط صحيح الأول"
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
            status.text = "اسمح بالصلاحية وبعدين اضغط تحميل تاني"
            return
        }

        val choice = qualitySpinner.selectedItemPosition
        busy = true
        downloadButton.isEnabled = false
        updateButton.isEnabled = false
        progressBar.progress = 0
        progressBar.visibility = View.VISIBLE
        status.text = "جاري التحميل..."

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
                        status.text = "جاري التحميل... $p%"
                    }
                }

                val file = workDir.listFiles()
                    ?.filter {
                        it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl")
                    }
                    ?.maxByOrNull { it.lastModified() }
                    ?: throw Exception("مفيش ملف اتحمّل")

                runOnUiThread { status.text = "جاري الحفظ في المعرض..." }
                val where = saveToGallery(file)

                runOnUiThread {
                    progressBar.progress = 100
                    status.text = "تم التحميل ✅\n${file.name}\nمكانه: $where"
                }
            } catch (e: Exception) {
                val m = e.message ?: ""
                val hint = if (m.contains("Precondition") || m.contains("HTTP Error 400")) {
                    "\n\nجرّب زرار «تحديث محرك التحميل» وبعدين حاول تاني"
                } else ""
                runOnUiThread {
                    status.text = "حصل خطأ: ${m.takeLast(300)}$hint"
                }
            } finally {
                busy = false
                runOnUiThread {
                    downloadButton.isEnabled = true
                    updateButton.isEnabled = true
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
