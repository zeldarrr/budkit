package me.kavishdevar.librepods.presentation.activities

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import me.kavishdevar.librepods.LibrePodsApplication
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.data.app.NightTheme
import me.kavishdevar.librepods.presentation.components.primitives.StyledScaffold
import me.kavishdevar.librepods.presentation.design.LibrePodsTheme
import me.kavishdevar.librepods.presentation.screens.onboarding.PrivacyPolicyPage

class PrivacyPolicyActivity : ComponentActivity() {
    val appDataRepository by lazy { (application as LibrePodsApplication).appDataRepository }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val settings by appDataRepository.settings.collectAsState()

            val systemDarkTheme = isSystemInDarkTheme()

            val darkTheme = when (settings.nightMode) {
                NightTheme.Dark -> true
                NightTheme.Light -> false
                NightTheme.System -> systemDarkTheme
            }

            val view = LocalView.current
            val window = (view.context as Activity).window

            LaunchedEffect(darkTheme) {
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
            }

            LibrePodsTheme(settings = settings, darkTheme = darkTheme) {
//                For demo screenshots
//                val windowInsetsController = WindowCompat.getInsetsController(window, window.decorView)
//                windowInsetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
//                windowInsetsController.hide(WindowInsetsCompat.Type.statusBars())

                StyledScaffold(
                    title = stringResource(R.string.privacy_policy),
                    navigateBack = { finish() },
                    // only the text scrolls, the button stays below it
                    collapsingTopBar = false
                ) { topPadding, bottomPadding ->
                    Box(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = topPadding, bottom = bottomPadding)) {
                        PrivacyPolicyPage { finish() }
                    }
                }
            }
        }
    }
}
