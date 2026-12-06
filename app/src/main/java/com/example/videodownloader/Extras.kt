package com.example.videodownloader

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.Gravity
import android.view.ViewGroup
import android.webkit.CookieManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File

object Cookies {

    // بنحفظ جلسة الدخول (إنستجرام وفيسبوك بس) من المتصفح الداخلي عشان المحرك يستخدمها
    fun save(ctx: Context) {
        try {
            val cm = CookieManager.getInstance()
            val sb = StringBuilder("# Netscape HTTP Cookie File\n")
            var any = false
            for (d in listOf("instagram.com", "facebook.com")) {
                val raw = cm.getCookie("https://www.$d") ?: continue
                for (part in raw.split(";")) {
                    val p = part.trim()
                    val eq = p.indexOf('=')
                    if (eq <= 0) continue
                    val name = p.substring(0, eq)
                    val value = p.substring(eq + 1)
                    sb.append(".$d\tTRUE\t/\tTRUE\t2147483647\t$name\t$value\n")
                    any = true
                }
            }
            val f = File(ctx.cacheDir, "cookies.txt")
            if (any) f.writeText(sb.toString()) else f.delete()
        } catch (e: Exception) {
        }
    }

    fun addTo(ctx: Context, req: YoutubeDLRequest, url: String) {
        val host = try {
            (Uri.parse(url).host ?: "").lowercase()
        } catch (e: Exception) {
            ""
        }
        val needs = host.endsWith("instagram.com") ||
            host.endsWith("facebook.com") ||
            host.endsWith("fb.watch")
        if (!needs) return
        val f = File(ctx.cacheDir, "cookies.txt")
        if (f.exists() && f.length() > 0L) {
            req.addOption("--cookies", f.absolutePath)
        }
    }
}

object Tiles {

    fun attach(act: AppCompatActivity) {
        try {
            val content = act.findViewById<ViewGroup>(android.R.id.content)
            val scroll = content.getChildAt(0) as? ScrollView ?: return
            val root = scroll.getChildAt(0) as? LinearLayout ?: return

            // هوية التطبيق: الاسم والوصف في أعلى الشاشة
            (root.getChildAt(0) as? TextView)?.text = "SnapFetch"
            (root.getChildAt(1) as? TextView)?.text = "منصة تحميل الفيديو"

            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.topMargin = (24 * act.resources.displayMetrics.density).toInt()
            root.addView(build(act), 2, lp)
        } catch (e: Exception) {
        }
    }

    private fun build(act: AppCompatActivity): LinearLayout {
        val d = act.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * d).toInt()

        val card = LinearLayout(act)
        card.orientation = LinearLayout.VERTICAL
        val bg = GradientDrawable()
        bg.setColor(Color.parseColor("#1A1F36"))
        bg.cornerRadius = dp(20).toFloat()
        card.background = bg
        card.setPadding(dp(16), dp(16), dp(16), dp(16))

        val label = TextView(act)
        label.text = "🌐 تصفّح وحمّل من جوه التطبيق"
        label.textSize = 13f
        label.setTextColor(Color.parseColor("#9AA3C0"))
        label.setTypeface(null, Typeface.BOLD)
        card.addView(label)

        val sites = listOf(
            Pair("▶ يوتيوب", "https://m.youtube.com"),
            Pair("📘 فيسبوك", "https://m.facebook.com"),
            Pair("📸 إنستجرام", "https://www.instagram.com"),
            Pair("🎵 تيك توك", "https://www.tiktok.com"),
            Pair("🐦 X", "https://x.com"),
            Pair("🔍 جوجل", "https://www.google.com")
        )
        for (r in 0 until 2) {
            val row = LinearLayout(act)
            row.orientation = LinearLayout.HORIZONTAL
            for (c in 0 until 3) {
                val site = sites[r * 3 + c]
                val t = TextView(act)
                t.text = site.first
                t.textSize = 14f
                t.setTextColor(Color.WHITE)
                t.gravity = Gravity.CENTER
                t.setPadding(dp(4), dp(14), dp(4), dp(14))
                val tb = GradientDrawable()
                tb.setColor(Color.parseColor("#252B48"))
                tb.cornerRadius = dp(12).toFloat()
                t.background = tb
                t.isClickable = true
                t.setOnClickListener {
                    val i = Intent(act, BrowserActivity::class.java)
                    i.putExtra("url", site.second)
                    act.startActivity(i)
                }
                val tlp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                tlp.marginStart = dp(4)
                tlp.marginEnd = dp(4)
                row.addView(t, tlp)
            }
            val rlp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            rlp.topMargin = dp(10)
            card.addView(row, rlp)
        }
        return card
    }
}
