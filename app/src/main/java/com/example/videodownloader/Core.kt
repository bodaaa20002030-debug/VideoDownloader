package com.example.videodownloader

import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import android.widget.Toast
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class QualityOption(
    val label: String,
    val height: Int,
    val audioOnly: Boolean,
    val sizeBytes: Long
)

class MediaInfo(
    val title: String,
    val uploader: String,
    val durationSec: Int,
    val thumbnail: String,
    val isPlaylist: Boolean,
    val playlistTotal: Int,
    val entryUrls: List<String>,
    val options: List<QualityOption>,
    val infoPath: String
)

class QuickInfo(
    val title: String,
    val uploader: String,
    val thumbnail: String
)

class HistoryItem(
    val title: String,
    val uri: String,
    val isAudio: Boolean,
    val mime: String,
    val time: Long
)

class SavedFile(
    val uri: String,
    val where: String,
    val name: String,
    val isAudio: Boolean,
    val mime: String
)

object Core {

    const val MAX_PLAYLIST = 30

    @Volatile var ready = false
    @Volatile var aria2Ready = false

    object State {
        @Volatile var running = false
        @Volatile var workerActive = false
        @Volatile var cancelRequested = false
        @Volatile var index = 0
        @Volatile var total = 0
        @Volatile var progress = 0
        @Volatile var stage = 0
        @Volatile var indeterminate = false
        @Volatile var title = ""
        @Volatile var message = ""
        @Volatile var messageOk = true
        @Volatile var currentProcessId = ""
        @Volatile var listener: (() -> Unit)? = null

        fun stageText(): String {
            return when (stage) {
                0 -> "جاري تجهيز الفيديو..."
                1 -> if (indeterminate) "جاري التحميل..." else "جاري التحميل $progress%"
                else -> "جاري الحفظ في المعرض..."
            }
        }

        fun fire() {
            val l = listener ?: return
            Handler(Looper.getMainLooper()).post { l() }
        }
    }

    private fun JSONObject.str(key: String): String =
        if (isNull(key)) "" else optString(key, "")

    fun init(app: Application) {
        YoutubeDL.getInstance().init(app)
        FFmpeg.getInstance().init(app)
        try {
            val cls = Class.forName("com.yausername.aria2c.Aria2c")
            val inst = cls.getMethod("getInstance").invoke(null)
            cls.getMethod("init", Context::class.java).invoke(inst, app)
            aria2Ready = true
        } catch (e: Throwable) {
            aria2Ready = false
        }
        ready = true
    }

    // بيرجع 9999 لو لازم نحدّث دلوقتي، و0 لو لأ
    fun updateAgeHours(ctx: Context): Long {
        val p = ctx.getSharedPreferences("meta", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val lastOk = p.getLong("lastUpdate", 0L)
        val lastTry = p.getLong("lastAttempt", 0L)
        val okAge = if (lastOk == 0L) 9999L else (now - lastOk) / 3600000L
        val tryAge = if (lastTry == 0L) 9999L else (now - lastTry) / 3600000L
        return if (okAge >= 24L && tryAge >= 3L) 9999L else 0L
    }

    fun update(ctx: Context) {
        val app = ctx.applicationContext
        val prefs = app.getSharedPreferences("meta", Context.MODE_PRIVATE)
        prefs.edit().putLong("lastAttempt", System.currentTimeMillis()).apply()
        var error: Exception? = null
        val t = Thread {
            try {
                YoutubeDL.getInstance().updateYoutubeDL(app)
            } catch (e: Exception) {
                error = e
            }
        }
        t.isDaemon = true
        t.start()
        t.join(30000L)
        if (t.isAlive) {
            throw Exception("التحديث بطيء (النت ضعيف). هكمل بالنسخة الحالية")
        }
        val err = error
        if (err != null) throw err
        prefs.edit().putLong("lastUpdate", System.currentTimeMillis()).apply()
    }

    fun videoFormat(maxHeight: Int): String {
        val h = if (maxHeight > 0) "[height<=$maxHeight]" else ""
        return "bv*$h[ext=mp4]+ba[ext=m4a]/b$h[ext=mp4]/bv*$h+ba/b$h/b"
    }

    fun fmtSize(b: Long): String {
        if (b <= 0L) return ""
        val mb = b / 1048576.0
        return if (mb >= 1024) {
            String.format(Locale.US, "~%.1f GB", mb / 1024)
        } else {
            String.format(Locale.US, "~%.0f MB", mb)
        }
    }

    fun fmtDuration(sec: Int): String {
        val h = sec / 3600
        val m = (sec % 3600) / 60
        val s = sec % 60
        return if (h > 0) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%d:%02d", m, s)
        }
    }

    fun cleanError(m: String): String {
        val lines = m.lines().filter { it.contains("ERROR") }
        val picked = if (lines.isNotEmpty()) {
            lines.takeLast(2).joinToString("\n")
        } else {
            m.takeLast(300)
        }
        return picked.trim()
    }

    fun errorHint(m: String): String {
        return when {
            m.contains("429") || m.contains("Too Many Requests") ->
                "\n\nيوتيوب بيحد من الطلبات مؤقتاً. استنى شوية وحاول تاني، وجرّب من غير الترجمة"
            m.contains("Precondition") || m.contains("HTTP Error 400") || m.contains("JavaScript") ->
                "\n\nجرّب زرار «تحديث محرك التحميل» وبعدين حاول تاني"
            m.contains("Sign in") || m.contains("not a bot") ->
                "\n\nيوتيوب طلب تأكيد إنك مش روبوت. جرّب تغيّر الشبكة أو حاول بعد شوية"
            m.contains("Private video") ->
                "\n\nالفيديو ده خاص ومينفعش يتحمّل"
            m.contains("Unsupported URL") ->
                "\n\nالرابط ده مش مدعوم"
            else -> ""
        }
    }

    fun genericOptions(): List<QualityOption> = listOf(
        QualityOption("أفضل جودة", 0, false, 0L),
        QualityOption("720p", 720, false, 0L),
        QualityOption("480p", 480, false, 0L),
        QualityOption("صوت فقط (MP3)", 0, true, 0L)
    )

    private fun hasCodec(c: String): Boolean = c.isNotEmpty() && c != "none" && c != "null"

    private fun sizeOf(f: JSONObject): Long {
        val a = f.optLong("filesize", 0L)
        if (a > 0L) return a
        return f.optLong("filesize_approx", 0L)
    }

    private fun better(f: JSONObject, cur: JSONObject): Boolean {
        val fm = f.str("ext") == "mp4"
        val cm = cur.str("ext") == "mp4"
        if (fm != cm) return fm
        return sizeOf(f) > sizeOf(cur)
    }

    fun looksLikePlaylist(url: String): Boolean {
        val u = url.lowercase()
        if (u.contains("/playlist")) return true
        return u.contains("list=") && !u.contains("v=") &&
            !u.contains("youtu.be/") && !u.contains("/shorts/")
    }

    // معاينة سريعة (اسم + صورة) من غير ما نشغّل المحرك
    fun quickInfo(url: String): QuickInfo? {
        val low = url.lowercase()
        val endpoint = when {
            low.contains("youtube.com") || low.contains("youtu.be") ->
                "https://www.youtube.com/oembed?format=json&url="
            low.contains("tiktok.com") ->
                "https://www.tiktok.com/oembed?url="
            else -> return null
        }
        return try {
            val conn = URL(endpoint + URLEncoder.encode(url, "UTF-8")).openConnection()
            conn.connectTimeout = 4000
            conn.readTimeout = 4000
            val body = conn.getInputStream().bufferedReader().use { it.readText() }
            val o = JSONObject(body)
            val title = o.str("title")
            if (title.isEmpty()) {
                null
            } else {
                QuickInfo(title, o.str("author_name"), o.str("thumbnail_url"))
            }
        } catch (e: Exception) {
            null
        }
    }

    fun cancelProcess(pid: String) {
        try {
            YoutubeDL.getInstance().destroyProcessById(pid)
        } catch (e: Exception) {
        }
    }

    fun fetchInfo(ctx: Context, url: String, processId: String): MediaInfo {
        val req = YoutubeDLRequest(url)
        req.addOption("--dump-single-json")
        req.addOption("--no-playlist")
        req.addOption("--flat-playlist")
        Cookies.addTo(ctx, req, url)
        req.addOption("--no-warnings")
        req.addOption("--cache-dir", File(ctx.cacheDir, "ytdlp").absolutePath)
        val resp = try {
            YoutubeDL.getInstance().execute(req, processId) { _, _, _ -> }
        } catch (e: Exception) {
            throw Exception(cleanError(e.message ?: ""))
        }
        val raw = resp.out
        val start = raw.indexOf('{')
        if (start < 0) throw Exception("ما قدرتش أقرأ معلومات الفيديو")
        val jsonText = raw.substring(start)
        val json = JSONObject(jsonText)

        if (json.optString("_type", "video") == "playlist") {
            val entries = json.optJSONArray("entries") ?: JSONArray()
            val urls = ArrayList<String>()
            for (i in 0 until entries.length()) {
                val e = entries.optJSONObject(i) ?: continue
                var u = e.str("url")
                if (!u.startsWith("http")) {
                    val id = e.str("id")
                    if (id.isEmpty()) continue
                    u = "https://www.youtube.com/watch?v=$id"
                }
                urls.add(u)
            }
            return MediaInfo(
                json.str("title").ifEmpty { "قائمة تشغيل" },
                json.str("uploader"),
                0,
                "",
                true,
                urls.size,
                urls,
                genericOptions(),
                ""
            )
        }

        // بنحفظ معلومات الفيديو عشان التحميل ما يعيدش الاستخراج
        var infoPath = ""
        try {
            val f = File(ctx.cacheDir, "info.json")
            f.writeText(jsonText)
            infoPath = f.absolutePath
        } catch (e: Exception) {
        }

        val title = json.str("title").ifEmpty { "فيديو" }
        val uploader = json.str("uploader").ifEmpty { json.str("channel") }
        val duration = json.optInt("duration", 0)
        val thumb = json.str("thumbnail")
        val formats = json.optJSONArray("formats") ?: JSONArray()

        var bestAudioM4a = 0L
        var bestAudioAny = 0L
        val bestByHeight = HashMap<Int, JSONObject>()
        for (i in 0 until formats.length()) {
            val f = formats.optJSONObject(i) ?: continue
            val hasV = hasCodec(f.str("vcodec"))
            val hasA = hasCodec(f.str("acodec"))
            if (!hasV && hasA) {
                val s = sizeOf(f)
                if (s > bestAudioAny) bestAudioAny = s
                if (f.str("ext") == "m4a" && s > bestAudioM4a) bestAudioM4a = s
            }
            val h = f.optInt("height", 0)
            if (hasV && h >= 144) {
                val cur = bestByHeight[h]
                if (cur == null || better(f, cur)) bestByHeight[h] = f
            }
        }
        val bestAudio = if (bestAudioM4a > 0L) bestAudioM4a else bestAudioAny

        val opts = ArrayList<QualityOption>()
        for (h in bestByHeight.keys.sortedDescending()) {
            val f = bestByHeight[h] ?: continue
            var size = sizeOf(f)
            if (size > 0L && !hasCodec(f.str("acodec"))) size += bestAudio
            opts.add(QualityOption("${h}p", h, false, size))
        }
        if (opts.isEmpty()) {
            return MediaInfo(
                title, uploader, duration, thumb, false, 0, emptyList(), genericOptions(), infoPath
            )
        }
        opts.add(QualityOption("صوت فقط (MP3)", 0, true, bestAudio))
        return MediaInfo(title, uploader, duration, thumb, false, 0, emptyList(), opts, infoPath)
    }

    fun loadBitmap(url: String): Bitmap? {
        return try {
            val conn = URL(url).openConnection()
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            conn.getInputStream().use { BitmapFactory.decodeStream(it) }
        } catch (e: Exception) {
            null
        }
    }

    private fun pickResult(dir: File): File? {
        return dir.listFiles()
            ?.filter {
                it.isFile &&
                    !it.name.endsWith(".part") &&
                    !it.name.endsWith(".ytdl") &&
                    !it.name.endsWith(".srt") &&
                    !it.name.endsWith(".vtt")
            }
            ?.maxByOrNull { it.lastModified() }
    }

    fun cancelCurrent() {
        State.cancelRequested = true
        val pid = State.currentProcessId
        if (pid.isNotEmpty()) {
            cancelProcess(pid)
        }
    }

    private fun toast(ctx: Context, msg: String) {
        val app = ctx.applicationContext
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(app, msg, Toast.LENGTH_LONG).show()
        }
    }

    private class Attempt(val aria: Boolean, val subs: Boolean, val info: Boolean)

    fun downloadOne(
        ctx: Context,
        url: String,
        infoPath: String,
        height: Int,
        audioOnly: Boolean,
        subs: Boolean,
        fast: Boolean,
        onProgress: (Int) -> Unit
    ): File {
        val dir = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "downloads")
        val wantAria = fast && aria2Ready
        val wantSubs = subs && !audioOnly
        val useInfo = infoPath.isNotEmpty() && File(infoPath).exists()

        // المحاولات بالترتيب: لو فشلت واحدة بنجرّب اللي بعدها
        val attempts = ArrayList<Attempt>()
        attempts.add(Attempt(wantAria, wantSubs, useInfo))
        if (useInfo) attempts.add(Attempt(wantAria, wantSubs, false))
        if (wantSubs) attempts.add(Attempt(wantAria, false, false))
        if (wantAria) attempts.add(Attempt(false, false, false))

        var lastError: Exception? = null
        for ((i, a) in attempts.withIndex()) {
            if (State.cancelRequested) break
            dir.deleteRecursively()
            dir.mkdirs()
            try {
                val req = YoutubeDLRequest(url)
                req.addOption("-o", dir.absolutePath + "/%(title).80s.%(ext)s")
                Cookies.addTo(ctx, req, url)
                req.addOption("--no-playlist")
                req.addOption("--cache-dir", File(ctx.cacheDir, "ytdlp").absolutePath)
                if (a.info) {
                    req.addOption("--load-info-json", infoPath)
                }
                if (audioOnly) {
                    req.addOption("-f", "ba/b")
                    req.addOption("-x")
                    req.addOption("--audio-format", "mp3")
                } else {
                    req.addOption("-f", videoFormat(height))
                    req.addOption("--merge-output-format", "mp4")
                    if (a.subs) {
                        req.addOption("--write-subs")
                        req.addOption("--write-auto-subs")
                        req.addOption("--sub-langs", "ar,en")
                        req.addOption("--embed-subs")
                    }
                }
                if (a.aria) {
                    req.addOption("--downloader", "libaria2c.so")
                    req.addOption("--downloader-args", "aria2c:-x 16 -s 16 -k 1M")
                }

                State.progress = 0
                State.stage = if (a.aria) 1 else 0
                State.indeterminate = true
                val pid = "dl-" + System.currentTimeMillis()
                State.currentProcessId = pid
                onProgress(0)

                var shown = 0
                YoutubeDL.getInstance().execute(req, pid) { p, _, _ ->
                    val v = p.toInt().coerceIn(0, 100)
                    if (State.stage == 0) {
                        State.stage = 1
                        State.indeterminate = false
                    }
                    if (v > shown) shown = v
                    onProgress(shown)
                }

                val f = pickResult(dir)
                if (f != null) return f
                throw Exception("مفيش ملف اتحمّل")
            } catch (e: Exception) {
                lastError = e
                if (State.cancelRequested) break
                val next = attempts.getOrNull(i + 1)
                if (a.subs && next != null && !next.subs) {
                    toast(ctx, "الترجمة مش متاحة دلوقتي، هنحمّل الفيديو من غيرها")
                }
            }
        }
        throw Exception(cleanError(lastError?.message ?: "تم الإلغاء"))
    }

    fun saveToGallery(ctx: Context, file: File): SavedFile {
        val ext = file.extension.lowercase()
        val isAudio = ext in listOf("mp3", "m4a", "opus", "aac", "ogg", "wav")
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: (if (isAudio) "audio/mpeg" else "video/mp4")
        val folder = if (isAudio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES
        val where = "$folder/VideoDownloader"
        var uriStr = ""

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues()
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
            values.put(MediaStore.MediaColumns.MIME_TYPE, mime)
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, where)
            values.put(MediaStore.MediaColumns.IS_PENDING, 1)
            val collection = if (isAudio) {
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
            val uri = ctx.contentResolver.insert(collection, values)
                ?: throw Exception("ما قدرتش أحفظ الملف")
            ctx.contentResolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
            }
            val done = ContentValues()
            done.put(MediaStore.MediaColumns.IS_PENDING, 0)
            ctx.contentResolver.update(uri, done, null, null)
            uriStr = uri.toString()
        } else {
            val dir = File(Environment.getExternalStoragePublicDirectory(folder), "VideoDownloader")
            dir.mkdirs()
            val target = File(dir, file.name)
            file.copyTo(target, overwrite = true)
            val latch = CountDownLatch(1)
            var found: Uri? = null
            MediaScannerConnection.scanFile(ctx, arrayOf(target.absolutePath), null) { _, u ->
                found = u
                latch.countDown()
            }
            latch.await(3, TimeUnit.SECONDS)
            uriStr = found?.toString() ?: ""
        }
        return SavedFile(uriStr, where, file.name, isAudio, mime)
    }

    fun loadHistory(ctx: Context): List<HistoryItem> {
        return synchronized(this) {
            val raw = ctx.getSharedPreferences("history", Context.MODE_PRIVATE)
                .getString("items", "[]") ?: "[]"
            val out = ArrayList<HistoryItem>()
            try {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    out.add(
                        HistoryItem(
                            o.optString("title"),
                            o.optString("uri"),
                            o.optBoolean("audio"),
                            o.optString("mime"),
                            o.optLong("time")
                        )
                    )
                }
            } catch (e: Exception) {
            }
            out
        }
    }

    private fun saveHistory(ctx: Context, list: List<HistoryItem>) {
        val arr = JSONArray()
        for (h in list) {
            val o = JSONObject()
            o.put("title", h.title)
            o.put("uri", h.uri)
            o.put("audio", h.isAudio)
            o.put("mime", h.mime)
            o.put("time", h.time)
            arr.put(o)
        }
        ctx.getSharedPreferences("history", Context.MODE_PRIVATE)
            .edit().putString("items", arr.toString()).apply()
    }

    fun addHistory(ctx: Context, item: HistoryItem) {
        synchronized(this) {
            val list = ArrayList<HistoryItem>()
            list.add(item)
            list.addAll(loadHistory(ctx))
            saveHistory(ctx, list.take(100))
        }
    }

    fun removeHistory(ctx: Context, uri: String) {
        synchronized(this) {
            saveHistory(ctx, loadHistory(ctx).filter { it.uri != uri })
        }
    }

    fun deleteMedia(ctx: Context, uri: String) {
        if (uri.isEmpty()) return
        try {
            ctx.contentResolver.delete(Uri.parse(uri), null, null)
        } catch (e: Exception) {
        }
    }
}
