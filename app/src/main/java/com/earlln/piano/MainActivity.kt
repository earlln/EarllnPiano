package com.earlln.piano

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.earlln.piano.library.ScoreLibrary
import com.earlln.piano.util.CrashLog
import com.earlln.piano.settings.KeyboardSettings
import androidx.activity.enableEdgeToEdge
import com.earlln.piano.ui.PianoCodeApp
import com.earlln.piano.ui.notation.SharedImport
import com.earlln.piano.ui.theme.PianoCodeTheme
import com.earlln.piano.update.AppUpdater

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        CrashLog.install(this)
        KeyboardSettings.load(this)
        ScoreLibrary.init(this)
        AppUpdater.init(this)
        // MusicXML handed over by another app; not again when the activity is made anew.
        if (savedInstanceState == null) SharedImport.receive(this, intent)
        setContent {
            PianoCodeTheme {
                PianoCodeApp()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        SharedImport.receive(this, intent)
    }

    override fun onResume() {
        super.onResume()
        // Back from "이 출처 허용": carry on with the update install.
        AppUpdater.onResume(this)
    }
}
