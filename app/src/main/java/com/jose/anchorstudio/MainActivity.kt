package com.jose.anchorstudio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jose.anchorstudio.ui.Accent
import com.jose.anchorstudio.ui.AppState
import com.jose.anchorstudio.ui.AskScreen
import com.jose.anchorstudio.ui.ResearchScreen
import com.jose.anchorstudio.ui.CourseScreen
import com.jose.anchorstudio.ui.GapsScreen
import com.jose.anchorstudio.ui.InkBlack
import com.jose.anchorstudio.ui.Muted
import com.jose.anchorstudio.ui.OffWhite
import com.jose.anchorstudio.ui.PublishScreen
import com.jose.anchorstudio.ui.ReviewScreen
import com.jose.anchorstudio.ui.SettingsScreen
import com.jose.anchorstudio.ui.Tab
import com.jose.anchorstudio.ui.WarmSurface

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                java.io.File(filesDir, "crash.txt").writeText(
                    android.util.Log.getStackTraceString(error))
            } catch (ignored: Exception) {
            }
            previous?.uncaughtException(thread, error)
        }
        StageLog.mark("MainActivity.onCreate")
        super.onCreate(savedInstanceState)
        StageLog.mark("setContent")
        setContent { AnchorStudioApp() }
    }
}

private val AnchorColors = darkColorScheme(
    primary = Accent,
    onPrimary = Color.White,
    background = InkBlack,
    onBackground = OffWhite,
    surface = WarmSurface,
    onSurface = OffWhite,
    surfaceVariant = WarmSurface,
    onSurfaceVariant = Muted,
    outline = Muted
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnchorStudioApp() {
    MaterialTheme(colorScheme = AnchorColors) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val state = remember { AppState(context, scope) }
        val snackbar = remember { SnackbarHostState() }

        LaunchedEffect(Unit) { state.start() }
        LaunchedEffect(state.statusMessage) {
            if (state.statusMessage.isNotBlank()) {
                snackbar.showSnackbar(state.statusMessage)
                state.statusMessage = ""
            }
        }

        val tabs: List<Pair<Tab, ImageVector>> = listOf(
            Tab.COURSE to Icons.AutoMirrored.Filled.List,
            Tab.GAPS to Icons.Filled.Build,
            Tab.REVIEW to Icons.Filled.Check,
            Tab.ASK to Icons.Filled.Search,
            Tab.RESEARCH to Icons.Filled.Info,
            Tab.PUBLISH to Icons.AutoMirrored.Filled.Send
        )

        Scaffold(
            containerColor = InkBlack,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("Anchor Studio", color = OffWhite,
                                fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            Text("da-da-DUM · curriculum development", color = Muted, fontSize = 11.sp)
                        }
                    },
                    actions = {
                        if (state.busy) {
                            CircularProgressIndicator(
                                color = Accent,
                                modifier = Modifier.padding(end = 8.dp)
                            )
                        }
                        IconButton(onClick = { state.showSettings = !state.showSettings }) {
                            Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = OffWhite)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = WarmSurface)
                )
            },
            bottomBar = {
                NavigationBar(containerColor = WarmSurface) {
                    for ((tab, icon) in tabs) {
                        val badgeCount = when (tab) {
                            Tab.GAPS -> state.openFindings.size
                            Tab.REVIEW -> state.pendingProposals.size
                            else -> 0
                        }
                        NavigationBarItem(
                            selected = state.tab == tab && !state.showSettings,
                            onClick = {
                                state.tab = tab
                                state.showSettings = false
                            },
                            icon = {
                                BadgedBox(badge = {
                                    if (badgeCount > 0) Badge { Text(badgeCount.toString()) }
                                }) {
                                    Icon(icon, contentDescription = tab.label)
                                }
                            },
                            label = { Text(tab.label, fontSize = 11.sp) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Accent,
                                selectedTextColor = Accent,
                                unselectedIconColor = Muted,
                                unselectedTextColor = Muted,
                                indicatorColor = Accent.copy(alpha = 0.16f)
                            )
                        )
                    }
                }
            },
            snackbarHost = { SnackbarHost(snackbar) }
        ) { padding ->
            Box(
                Modifier.fillMaxSize().padding(padding).background(InkBlack)
            ) {
                when {
                    state.loading -> Column(
                        Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Spacer(Modifier.padding(top = 120.dp))
                        CircularProgressIndicator(color = Accent)
                        Text("Loading the course graph…", color = Muted,
                            modifier = Modifier.padding(top = 16.dp))
                        Text("Seeding 6 weeks, 13 mechanics chapters, glossary, outcomes.",
                            color = Muted, fontSize = 12.sp)
                    }
                    state.showSettings -> SettingsScreen(state)
                    else -> when (state.tab) {
                        Tab.COURSE -> CourseScreen(state)
                        Tab.GAPS -> GapsScreen(state)
                        Tab.REVIEW -> ReviewScreen(state)
                        Tab.ASK -> AskScreen(state)
                        Tab.RESEARCH -> ResearchScreen(state)
                        Tab.PUBLISH -> PublishScreen(state)
                    }
                }
            }
        }
    }
}
