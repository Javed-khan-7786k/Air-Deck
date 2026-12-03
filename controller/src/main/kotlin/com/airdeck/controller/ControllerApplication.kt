package com.airdeck.controller

import android.app.Application
import com.airdeck.controller.data.ControllerPreferencesRepository

class ControllerApplication : Application() {
    lateinit var preferencesRepository: ControllerPreferencesRepository
        private set

    override fun onCreate() {
        super.onCreate()
        preferencesRepository = ControllerPreferencesRepository(this)
    }
}

