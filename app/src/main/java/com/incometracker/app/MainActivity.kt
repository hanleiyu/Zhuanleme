package com.incometracker.app

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.incometracker.app.ui.AppRoot
import com.incometracker.app.ui.IncomeViewModel
import com.incometracker.app.ui.theme.IncomeTheme
import com.incometracker.app.widget.EarnedWidgetRefresh
import com.incometracker.app.widget.EarnedWidgetUpdater
import java.util.Locale

class MainActivity : ComponentActivity() {

    private val viewModel: IncomeViewModel by viewModels {
        IncomeViewModel.factory((application as IncomeApplication).repository)
    }

    /** The app is Chinese only; this also makes the Material date and time pickers Chinese. */
    override fun attachBaseContext(newBase: Context) {
        val config = Configuration(newBase.resources.configuration).apply { setLocale(Locale.SIMPLIFIED_CHINESE) }
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent {
            IncomeTheme { AppRoot(viewModel) }
        }
    }

    override fun onResume() {
        super.onResume()
        if (EarnedWidgetRefresh.hasWidgets(this)) {
            EarnedWidgetRefresh.recover(this, replaceWork = true)
        } else {
            EarnedWidgetUpdater.updateAll(this)
        }
    }
}
