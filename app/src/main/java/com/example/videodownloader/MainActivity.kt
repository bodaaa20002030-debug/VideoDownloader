package com.example.videodownloader

import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this)
        layout.orientation = LinearLayout.VERTICAL
        layout.setPadding(48, 48, 48, 48)

        val linkBox = EditText(this)
        linkBox.hint = "الصق رابط الفيديو هنا"

        val button = Button(this)
        button.text = "تحميل"

        val status = TextView(this)
        status.textSize = 18f
        status.gravity = Gravity.CENTER

        button.setOnClickListener {
            val link = linkBox.text.toString().trim()
            status.text = if (link.isEmpty()) "اكتب الرابط الأول" else "الرابط اللي كتبته: $link"
        }

        layout.addView(linkBox)
        layout.addView(button)
        layout.addView(status)
        setContentView(layout)
    }
}
