package com.player1.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.FragmentActivity

/** Debug-only screen shown after a crash: the report can be copied without a computer. */
class CrashActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_crash)

        val report = CrashHandler.readReport(application) ?: "No crash report was found."
        findViewById<TextView>(R.id.crash_report).text = report

        findViewById<Button>(R.id.crash_copy).setOnClickListener {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("oneplayer crash", report))
            Toast.makeText(this, "Crash report copied", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.crash_close).setOnClickListener { finish() }
    }
}
