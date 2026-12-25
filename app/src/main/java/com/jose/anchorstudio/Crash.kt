package com.jose.anchorstudio

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.ScrollView
import android.widget.TextView
import java.io.File

object StageLog {
    @Volatile var lastStage: String = "process start"
    fun mark(stage: String) {
        lastStage = stage
    }
}

class AnchorApp : Application() {
    override fun onCreate() {
        super.onCreate()
        StageLog.mark("Application.onCreate")
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            val trace = "Stage: ${StageLog.lastStage}\n\n" + Log.getStackTraceString(error)
            try {
                val dir = getExternalFilesDir(null) ?: filesDir
                File(dir, "crash.txt").writeText(trace)
            } catch (ignored: Exception) {
            }
            try {
                val intent = Intent(this, CrashActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    .putExtra("trace", trace)
                startActivity(intent)
            } catch (ignored: Exception) {
            }
            previous?.uncaughtException(thread, error)
        }
    }
}

class CrashActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = TextView(this).apply {
            text = "Anchor Studio crashed.\nScreenshot this and send it.\n\n" +
                (intent.getStringExtra("trace") ?: "No trace captured.")
            textSize = 12f
            setPadding(32, 32, 32, 32)
            setTextIsSelectable(true)
        }
        setContentView(ScrollView(this).apply { addView(text) })
    }
}
