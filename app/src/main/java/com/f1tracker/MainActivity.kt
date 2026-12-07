package com.f1tracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.f1tracker.data.local.F1DataProvider
import com.f1tracker.ui.redesign.shell.UpdateProgress
import com.f1tracker.ui.redesign.shell.UpdateSheet
import com.f1tracker.ui.navigation.AppNavigation
import androidx.compose.ui.graphics.toArgb
import com.f1tracker.ui.design.BoxColors
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.util.ApkDownloader
import com.f1tracker.util.DownloadState
import com.f1tracker.util.WaitReason
import kotlinx.coroutines.Job
import com.f1tracker.util.UpdateChecker
import com.f1tracker.util.UpdateStatus
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    
    @Inject
    lateinit var updateChecker: UpdateChecker
    
    private val liveClient by lazy {
        com.f1tracker.data.live.SignalRLiveTimingClient.getInstance()
    }
    
    private val raceViewModel: com.f1tracker.ui.viewmodels.RaceViewModel by lazy {
        androidx.lifecycle.ViewModelProvider(this)[com.f1tracker.ui.viewmodels.RaceViewModel::class.java]
    }
    
    // State to hold intent data (url, target_tab)
    private val intentData = mutableStateOf<Pair<String, String>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.f1tracker.ui.redesign.today.lab.HomeLab.init(this)

        // Draw behind black system bars with light icons; screens apply the insets themselves.
        val barColor = BoxColors().ground.toArgb()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(barColor),
            navigationBarStyle = SystemBarStyle.dark(barColor),
        )

        // Handle the launch intent once; a recreated activity has already handled it.
        if (savedInstanceState == null) {
            handleIntent(intent)
        }
        
        // Request notification permission for Android 13+
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            val permission = android.Manifest.permission.POST_NOTIFICATIONS
            if (checkSelfPermission(permission) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(permission), 101)
            }
        }

        // Subscribe to FCM topic for notifications
        com.google.firebase.messaging.FirebaseMessaging.getInstance().subscribeToTopic("all_users")
            .addOnCompleteListener { task ->
                if (!task.isSuccessful) {
                    android.util.Log.w("MainActivity", "Subscribe to topic failed", task.exception)
                } else {
                    android.util.Log.d("MainActivity", "Subscribed to topic: all_users")
                }
            }

        // Load F1 driver and team data from JSON files
        loadF1Data()
        
        // Manage SignalR connection based on session state (persists across navigation)
        lifecycleScope.launch {
            raceViewModel.raceWeekendState.collect { state ->
                android.util.Log.d("SignalR-Debug", "=== RaceWeekendState Changed ===")
                android.util.Log.d("SignalR-Debug", "State type: ${state::class.simpleName}")
                
                val shouldConnect = when (state) {
                    is com.f1tracker.data.models.RaceWeekendState.Active -> {
                        android.util.Log.d("SignalR-Debug", "Active state - Race: ${state.race.raceName}")
                        android.util.Log.d("SignalR-Debug", "currentEvent: ${state.currentEvent}")
                        android.util.Log.d("SignalR-Debug", "currentEvent?.isLive: ${state.currentEvent?.isLive}")
                        android.util.Log.d("SignalR-Debug", "upcomingEvents: ${state.upcomingEvents.size}")
                        android.util.Log.d("SignalR-Debug", "completedEvents: ${state.completedEvents.size}")
                        state.currentEvent?.isLive == true
                    }
                    is com.f1tracker.data.models.RaceWeekendState.ComingUp -> {
                        android.util.Log.d("SignalR-Debug", "ComingUp state - Race: ${state.race.raceName}")
                        false
                    }
                    is com.f1tracker.data.models.RaceWeekendState.Loading -> {
                        android.util.Log.d("SignalR-Debug", "Loading state")
                        false
                    }
                    is com.f1tracker.data.models.RaceWeekendState.Error -> {
                        android.util.Log.d("SignalR-Debug", "Error state: ${state.message}")
                        false
                    }
                    is com.f1tracker.data.models.RaceWeekendState.SeasonCompleted -> {
                        android.util.Log.d("SignalR-Debug", "Season Completed state")
                        false
                    }
                }
                
                android.util.Log.d("SignalR-Debug", "shouldConnect = $shouldConnect")
                
                if (shouldConnect) {
                    android.util.Log.d("SignalR-Debug", ">>> Calling liveClient.connect()")
                    liveClient.connect()
                } else {
                    android.util.Log.d("SignalR-Debug", ">>> Calling liveClient.disconnect()")
                    liveClient.disconnect()
                }
            }
        }
        
        setContent {
            var updateStatus by remember { mutableStateOf<UpdateStatus?>(null) }
            var showUpdateDialog by remember { mutableStateOf(false) }
            var updateProgress by remember { mutableStateOf<UpdateProgress>(UpdateProgress.Ready) }
            var downloadJob by remember { mutableStateOf<Job?>(null) }
            var downloadedUpdate by remember { mutableStateOf<android.net.Uri?>(null) }
            
            // Check for updates on startup
            LaunchedEffect(Unit) {
                lifecycleScope.launch {
                    val status = updateChecker.checkForUpdate()
                    if (status is UpdateStatus.UpdateAvailable) {
                        updateStatus = status
                        if (status.shouldShowDialog) {
                            com.f1tracker.util.AnalyticsLogger.appUpdateShown(status.release.tagName)
                            showUpdateDialog = true
                        }
                    }
                }
            }
            
            BoxTheme {
                AppNavigation(
                    updateStatus = updateStatus,
                    showUpdateDialog = showUpdateDialog,
                    onShowUpdateDialogChange = { showUpdateDialog = it },
                    intentData = intentData.value,
                    onIntentHandled = { intentData.value = null }
                )
                
                // The update offer: a sheet that also shows the download, then hands over to the installer.
                if (showUpdateDialog && updateStatus is UpdateStatus.UpdateAvailable) {
                    val status = updateStatus as UpdateStatus.UpdateAvailable
                    UpdateSheet(
                        release = status.release,
                        sizeBytes = status.sizeBytes,
                        progress = updateProgress,
                        onUpdate = {
                            val downloader = ApkDownloader(this@MainActivity)
                            val ready = downloadedUpdate
                            if (updateProgress == UpdateProgress.ReadyToInstall && ready != null) {
                                downloader.installApk(ready)
                            } else {
                                com.f1tracker.util.AnalyticsLogger.appUpdateStarted(status.release.tagName)
                                updateProgress = UpdateProgress.Waiting(WaitReason.Connecting)
                                downloadJob?.cancel()
                                downloadJob = lifecycleScope.launch {
                                    downloader.download(status.downloadUrl).collect { state ->
                                        when (state) {
                                            is DownloadState.Waiting -> updateProgress = UpdateProgress.Waiting(state.reason)
                                            is DownloadState.Downloading -> updateProgress = UpdateProgress.Downloading(state.progress)
                                            is DownloadState.Downloaded -> {
                                                downloadedUpdate = state.uri
                                                updateProgress = UpdateProgress.ReadyToInstall
                                                // The installer opens over the app only while it is in front;
                                                // otherwise the sheet's Install button opens it later.
                                                if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                                                    downloader.installApk(state.uri)
                                                }
                                            }
                                            is DownloadState.Error -> updateProgress = UpdateProgress.Failed
                                            DownloadState.Idle -> Unit
                                        }
                                    }
                                }
                            }
                        },
                        onCancel = {
                            downloadJob?.cancel()
                            downloadJob = null
                            updateProgress = UpdateProgress.Ready
                        },
                        onDismiss = {
                            showUpdateDialog = false
                            if (updateProgress is UpdateProgress.Failed) updateProgress = UpdateProgress.Ready
                        },
                    )
                }
            }
        }
    }
    
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /**
     * Reads the notification extras: `url` opens an article or video, `target_tab` selects a tab.
     * A URL without a tab opens over the news feed; a tab without a URL only switches tabs.
     */
    private fun handleIntent(intent: android.content.Intent?) {
        // Design lab extras pick Home's design and data, and show Home.
        if (com.f1tracker.ui.redesign.today.lab.HomeLab.applyIntent(intent)) {
            intentData.value = "" to "home"
            return
        }
        // A game key in `open_game` opens that game over the app (from notifications and for testing).
        com.f1tracker.ui.games.Game.fromKey(intent?.getStringExtra("open_game"))?.let { game ->
            intent?.removeExtra("open_game")
            startActivity(android.content.Intent(this, com.f1tracker.ui.games.GamesActivity::class.java).putExtra(com.f1tracker.ui.games.GamesActivity.EXTRA_GAME, game.key))
            return
        }
        val url = intent?.getStringExtra("url")
        val targetTab = intent?.getStringExtra("target_tab")
        if (!url.isNullOrEmpty()) {
            intentData.value = url to (targetTab ?: "news")
        } else if (!targetTab.isNullOrBlank()) {
            intentData.value = "" to targetTab
        }
    }
    
    override fun onDestroy() {
        super.onDestroy()
        // Only disconnect when app is being killed (not just paused)
        if (isFinishing) {
            liveClient.disconnect()
        }
    }
    
    private fun loadF1Data() {
        try {
            val driversJson = assets.open("f1_2026_drivers_reformed.json").bufferedReader().use { it.readText() }
            val teamsJson = assets.open("f1_2026_teams_reformed.json").bufferedReader().use { it.readText() }
            F1DataProvider.loadData(driversJson, teamsJson)
            
            // Load ESPN race IDs
            val raceIdsJson = assets.open("espn_2026_race_ids.json").bufferedReader().use { it.readText() }
            com.f1tracker.data.local.ESPNRaceIdProvider.loadData(raceIdsJson)
        } catch (e: Exception) {
            android.util.Log.e("MainActivity", "Failed to load F1 data: ${e.message}")
        }
    }
}

