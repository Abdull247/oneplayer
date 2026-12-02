package com.player1.app

import android.app.Application
import android.content.Intent
import android.os.Build
import android.os.Process
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Debug-only uncaught exception handler. It saves the report to a file and opens [CrashActivity] in
 * its own process, so a crash can still be read and copied off a device without a computer or adb.
 */
internal object CrashHandler {

    private const val TAG = "CrashHandler"
    private const val FILE_NAME = "last_crash.txt"

    fun install(app: Application) {
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            val report = buildReport(thread, error)
            runCatching { reportFile(app).writeText(report) }
                .onFailure { Log.e(TAG, "Could not write the crash report", it) }
            Log.e(TAG, report)
            runCatching {
                app.startActivity(
                    Intent(app, CrashActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                )
            }.onFailure { Log.e(TAG, "Could not open the crash screen", it) }
            // Let the crash screen come up in its own process, then end this (broken) one.
            Thread {
                runCatching { Thread.sleep(700) }
                Process.killProcess(Process.myPid())
                kotlin.system.exitProcess(10)
            }.start()
        }
    }

    fun reportFile(app: Application): File = File(app.filesDir, FILE_NAME)

    fun readReport(app: Application): String? = reportFile(app).takeIf { it.isFile }?.readText()

    private fun buildReport(thread: Thread, error: Throwable): String {
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        return buildString {
            appendLine("oneplayer crash report")
            appendLine("App: ${BuildConfig.VERSION_NAME} (debug)")
            appendLine("Time: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("ABI: ${Build.SUPPORTED_ABIS.joinToString(", ")}")
            appendLine("Thread: ${thread.name}")
            appendLine()
            append(trace)
        }
    }
}
