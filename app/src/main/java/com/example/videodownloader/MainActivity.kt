package com.example.videodownloader

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = TextView(this)
        text.text = "أهلاً! ده أول تطبيق ليا"
        text.textSize = 24f
        text.setPadding(48, 48, 48, 48)
        setContentView(text)
    }
}
