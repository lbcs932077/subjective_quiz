package com.yiqiu.subjectivequiz

import android.os.Bundle
import android.content.Intent
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import com.yiqiu.subjectivequiz.ui.LocalEyeComfort
import com.yiqiu.subjectivequiz.ui.EyeComfortWindowEffect
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import com.yiqiu.subjectivequiz.state.QuizRepository
import com.yiqiu.subjectivequiz.ui.QuizApp
import com.yiqiu.subjectivequiz.ui.AppTheme
import org.opencv.android.OpenCVLoader

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        runCatching { androidx.work.WorkManager.getInstance(this).cancelUniqueWork("knowledge-maintenance") }
        getSystemService(android.app.NotificationManager::class.java)?.let { it.cancel(170); it.cancel(171) }
        OpenCVLoader.initLocal()
        val repository = ViewModelProvider(this)[QuizViewModel::class.java].repository
        setContent {
            val dark = isSystemInDarkTheme()
            SideEffect {
                val bars = WindowCompat.getInsetsController(window, window.decorView)
                window.statusBarColor = android.graphics.Color.TRANSPARENT
                window.navigationBarColor = android.graphics.Color.TRANSPARENT
                if (android.os.Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
                bars.isAppearanceLightStatusBars = !dark
                bars.isAppearanceLightNavigationBars = !dark
            }
            AppTheme(dark = dark, seedColor = repository.themePreferences.seedColor) {
                CompositionLocalProvider(LocalEyeComfort provides repository.eyeComfortPreferences) {
                    EyeComfortWindowEffect()
                    QuizApp(repository)
                }
            }
        }
    }
}

class QuizViewModel(application: Application) : AndroidViewModel(application) {
    val repository = QuizRepository(application)
}
