package com.incometracker.app.ui

import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.incometracker.app.R
import com.incometracker.app.ui.calendar.CalendarScreen
import com.incometracker.app.ui.dialogs.SheetHost
import com.incometracker.app.ui.summary.SummaryScreen
import com.incometracker.app.ui.theme.AppColors
import com.incometracker.app.ui.today.TodayScreen
import kotlinx.coroutines.launch

private enum class Tab(val label: String, @DrawableRes val icon: Int) {
    TODAY("今日", R.drawable.ic_clock),
    CALENDAR("日历", R.drawable.ic_calendar),
    SUMMARY("汇总", R.drawable.ic_bar_chart),
}

@Composable
fun AppRoot(viewModel: IncomeViewModel) {
    val engine by viewModel.engine.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
    val context = LocalContext.current
    val snackbars = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            if (viewModel.sheets.value.isEmpty()) {
                snackbars.currentSnackbarData?.dismiss()
                launch { snackbars.showSnackbar(message, duration = SnackbarDuration.Long) }
            } else {
                // A dialog is its own window and would cover the snackbar.
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            }
        }
    }

    Scaffold(
        containerColor = AppColors.Background,
        bottomBar = { BottomBar(tab, onSelect = { tab = it }) },
    ) { insets ->
        Box(Modifier.fillMaxSize().padding(insets)) {
            engine?.let {
                when (tab) {
                    Tab.TODAY -> TodayScreen(it, viewModel)
                    Tab.CALENDAR -> CalendarScreen(it, viewModel)
                    Tab.SUMMARY -> SummaryScreen(it, viewModel)
                }
                SheetHost(it, viewModel)
            }
            // At the top: the bottom is where the export and import buttons are, for example to try again.
            SnackbarHost(snackbars, Modifier.align(Alignment.TopCenter)) {
                Snackbar(it, containerColor = AppColors.TextPrimary, contentColor = Color.White)
            }
        }
    }
}

@Composable
private fun BottomBar(selected: Tab, onSelect: (Tab) -> Unit) {
    Column(Modifier.background(AppColors.Card)) {
        HorizontalDivider(thickness = 1.dp, color = AppColors.Border)
        NavigationBar(containerColor = AppColors.Card, tonalElevation = 0.dp) {
            Tab.entries.forEach { tab ->
                NavigationBarItem(
                    selected = tab == selected,
                    onClick = { onSelect(tab) },
                    icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                    label = { Text(tab.label, fontSize = 13.sp, fontWeight = FontWeight.Bold) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = AppColors.Emerald,
                        selectedTextColor = AppColors.Emerald,
                        indicatorColor = Color.Transparent,
                        unselectedIconColor = AppColors.TextSecondary,
                        unselectedTextColor = AppColors.TextSecondary,
                    ),
                )
            }
        }
    }
}
