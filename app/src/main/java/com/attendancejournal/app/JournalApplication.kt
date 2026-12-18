package com.attendancejournal.app

import android.app.Application
import com.attendancejournal.app.crash.CrashHandler

class JournalApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashHandler.install(this)
    }
}
