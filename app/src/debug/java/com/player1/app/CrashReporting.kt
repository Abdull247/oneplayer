package com.player1.app

/** Debug: install the crash reporter that shows [CrashActivity] when the app crashes. */
internal fun MainApplication.installCrashReporting() {
    CrashHandler.install(this)
}
