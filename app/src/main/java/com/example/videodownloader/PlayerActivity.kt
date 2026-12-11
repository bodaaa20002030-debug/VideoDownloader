package com.example.videodownloader

import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.MediaController
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import androidx.appcompat.app.AppCompatActivity

class PlayerActivity : AppCompatActivity() {

    private lateinit var video: VideoView
    private lateinit var controller: MediaController
    private lateinit var spinner: ProgressBar
    private lateinit var seekHint: TextView
    private val handler = Handler(Looper.getMainLooper())
    private val hideHint = Runnable { seekHint.visibility = View.GONE }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK

        val uri = intent.data
        if (uri == null) {
            finish()
            return
        }

        val root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)

        video = VideoView(this)
        root.addView(
            video,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.CENTER
            )
        )

        val titleView = TextView(this)
        titleView.text = intent.getStringExtra("title") ?: ""
        titleView.setTextColor(Color.parseColor("#CCFFFFFF"))
        titleView.textSize = 14f
        titleView.maxLines = 1
        titleView.ellipsize = TextUtils.TruncateAt.END
        titleView.setPadding(dp(16), dp(10), dp(16), dp(10))
        root.addView(
            titleView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
            )
        )

        spinner = ProgressBar(this)
        root.addView(
            spinner,
            FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER)
        )

        seekHint = TextView(this)
        seekHint.setTextColor(Color.WHITE)
        seekHint.textSize = 20f
        seekHint.gravity = Gravity.CENTER
        seekHint.setPadding(dp(18), dp(12), dp(18), dp(12))
        val hintBg = GradientDrawable()
        hintBg.setColor(Color.parseColor("#99000000"))
        hintBg.cornerRadius = dp(24).toFloat()
        seekHint.background = hintBg
        seekHint.visibility = View.GONE
        root.addView(
            seekHint,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        )

        setContentView(root)

        controller = MediaController(this)
        controller.setAnchorView(video)
        video.setMediaController(controller)

        // ضغطتين على الجنب: ±10 ثواني، وضغطة واحدة: إظهار/إخفاء الأزرار
        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (controller.isShowing) controller.hide() else controller.show(3000)
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                val left = e.x < video.width / 2f
                skip(if (left) -10000 else 10000, left)
                return true
            }
        })
        video.setOnTouchListener { _, ev ->
            detector.onTouchEvent(ev)
            true
        }

        video.setOnPreparedListener { mp ->
            spinner.visibility = View.GONE
            mp.start()
        }
        video.setOnInfoListener { _, what, _ ->
            if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START) {
                spinner.visibility = View.VISIBLE
            } else if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END ||
                what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START
            ) {
                spinner.visibility = View.GONE
            }
            true
        }
        video.setOnErrorListener { _, _, _ ->
            spinner.visibility = View.GONE
            Toast.makeText(
                this,
                "ما قدرتش أشغّل الفيديو. لو ده معاينة، الرابط ممكن يكون محمي، حمّله وشغّله بعدها",
                Toast.LENGTH_LONG
            ).show()
            true
        }

        val headers = HashMap<String, String>()
        val hb = intent.getBundleExtra("headers")
        if (hb != null) {
            for (k in hb.keySet()) {
                val v = hb.getString(k)
                if (v != null) headers[k] = v
            }
        }
        if (headers.isNotEmpty()) {
            video.setVideoURI(uri, headers)
        } else {
            video.setVideoURI(uri)
        }

        Toast.makeText(this, "اضغط مرتين على الجنب: ⏪10 / 10⏩", Toast.LENGTH_SHORT).show()
    }

    private fun skip(deltaMs: Int, left: Boolean) {
        val dur = video.duration
        var target = video.currentPosition + deltaMs
        if (target < 0) target = 0
        if (dur > 0 && target > dur) target = dur
        video.seekTo(target)
        showHint(if (left) "⏪ 10" else "10 ⏩", left)
    }

    private fun showHint(text: String, left: Boolean) {
        val lp = seekHint.layoutParams as FrameLayout.LayoutParams
        lp.gravity = (if (left) Gravity.LEFT else Gravity.RIGHT) or Gravity.CENTER_VERTICAL
        lp.leftMargin = dp(40)
        lp.rightMargin = dp(40)
        seekHint.layoutParams = lp
        seekHint.text = text
        seekHint.visibility = View.VISIBLE
        handler.removeCallbacks(hideHint)
        handler.postDelayed(hideHint, 700)
    }

    override fun onPause() {
        super.onPause()
        if (::video.isInitialized && video.isPlaying) video.pause()
    }

    override fun onDestroy() {
        handler.removeCallbacks(hideHint)
        super.onDestroy()
    }
}
