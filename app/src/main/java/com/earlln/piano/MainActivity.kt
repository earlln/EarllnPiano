package com.earlln.piano

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.earlln.piano.library.ScoreLibrary
import com.earlln.piano.util.CrashLog
import com.earlln.piano.settings.KeyboardSettings
import androidx.activity.enableEdgeToEdge
import com.earlln.piano.ui.PianoCodeApp
import com.earlln.piano.ui.theme.PianoCodeTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        CrashLog.install(this)
        KeyboardSettings.load(this)
        ScoreLibrary.init(this)
        setContent {
            PianoCodeTheme {
                PianoCodeApp()
            }
        }
    }
}
