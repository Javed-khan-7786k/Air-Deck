package com.airdeck.target

import android.app.Application
import com.airdeck.target.data.TargetPreferencesRepository

class TargetApplication : Application() {
    lateinit var preferencesRepository: TargetPreferencesRepository
        private set

    override fun onCreate() {
        super.onCreate()
        preferencesRepository = TargetPreferencesRepository(this)
    }
}

