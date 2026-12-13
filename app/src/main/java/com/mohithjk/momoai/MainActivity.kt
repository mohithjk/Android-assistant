package com.mohithjk.momoai

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.mohithjk.momoai.ui.MomoChatScreen
import com.mohithjk.momoai.ui.MomoColors
import com.mohithjk.momoai.ui.MomoTheme
import com.mohithjk.momoai.ui.MomoViewModel
import com.mohithjk.momoai.ui.OverlayCatScreen
import com.mohithjk.momoai.ui.RoutinesRemindersScreen
import com.mohithjk.momoai.ui.SettingsPermissionsScreen

private data class NavTab(val label: String, val icon: ImageVector)

class MainActivity : ComponentActivity() {
    private val vm: MomoViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleLaunchIntent(intent)

        val tabs = listOf(
            NavTab("Momo Chat", Icons.Default.ChatBubble),
            NavTab("Routines", Icons.Default.Schedule),
            NavTab("Overlay", Icons.Default.Pets),
            NavTab("Settings", Icons.Default.Settings),
        )

        setContent {
            MomoTheme {
                var selectedTab by rememberSaveable { mutableIntStateOf(0) }
                Scaffold(
                    containerColor = MomoColors.Canvas,
                    bottomBar = {
                        NavigationBar(containerColor = MomoColors.Sheet) {
                            tabs.forEachIndexed { idx, tab ->
                                NavigationBarItem(
                                    selected = selectedTab == idx,
                                    onClick = { selectedTab = idx },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = { Text(tab.label) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MomoColors.Violet,
                                        selectedTextColor = MomoColors.Violet,
                                        unselectedIconColor = MomoColors.InkMuted,
                                        unselectedTextColor = MomoColors.InkMuted,
                                        indicatorColor = MomoColors.VioletDim,
                                    ),
                                )
                            }
                        }
                    },
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    ) {
                        when (selectedTab) {
                            0 -> MomoChatScreen(vm)
                            1 -> RoutinesRemindersScreen(vm)
                            2 -> OverlayCatScreen(vm)
                            3 -> SettingsPermissionsScreen(vm)
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLaunchIntent(intent)
    }

    private fun handleLaunchIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_START_VOICE, false) == true) {
            intent.removeExtra(EXTRA_START_VOICE)
            (application as MomoApp).container.voiceManager.startListening()
        }
    }

    companion object {
        const val EXTRA_START_VOICE = "extra_start_voice"
    }
}
