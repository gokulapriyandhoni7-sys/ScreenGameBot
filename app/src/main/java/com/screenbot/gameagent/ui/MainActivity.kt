package com.screenbot.gameagent.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.screenbot.gameagent.service.AgentController
import com.screenbot.gameagent.service.GameAccessibilityService
import com.screenbot.gameagent.service.ScreenVisionService
import com.screenbot.gameagent.ui.theme.BgDark
import com.screenbot.gameagent.ui.theme.MintPrimary
import com.screenbot.gameagent.ui.theme.ScreenAgentTheme
import com.screenbot.gameagent.ui.theme.SurfaceDark
import com.screenbot.gameagent.ui.theme.TextPrimary

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val mediaProjectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            val intent = Intent(this, ScreenVisionService::class.java).apply {
                putExtra(ScreenVisionService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(ScreenVisionService.EXTRA_RESULT_DATA, data)
            }
            ContextCompat.startForegroundService(this, intent)
        }
    }

    private val overlayPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        refreshPermissionState()
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        refreshPermissionState()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        refreshPermissionState()

        setContent {
            ScreenAgentTheme {
                ScreenAgentRoot(
                    viewModel = viewModel,
                    onRequestAccessibility = {
                        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    },
                    onRequestOverlay = {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:$packageName")
                        )
                        overlayPermissionLauncher.launch(intent)
                    },
                    onRequestNotifications = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onStartOverlayService = {
                        val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                        mediaProjectionLauncher.launch(mgr.createScreenCaptureIntent())
                    },
                    onStopOverlayService = {
                        startService(
                            Intent(this, ScreenVisionService::class.java).apply {
                                action = ScreenVisionService.ACTION_STOP
                            }
                        )
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionState()
    }

    private fun refreshPermissionState() {
        val hasOverlay = Settings.canDrawOverlays(this)
        val hasNotif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        AgentController.updatePermissions(hasOverlay = hasOverlay, hasNotifications = hasNotif)

        // Also sync accessibility state in case service was enabled while app was backgrounded
        if (!AgentController.state.value.isAccessibilityConnected && isAccessibilityServiceEnabled()) {
            // AccessibilityService#onServiceConnected attaches the real service ref; this is just fallback check
        }
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val enabledServices = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val target = "$packageName/${GameAccessibilityService::class.java.name}"
        val shortTarget = "$packageName/.service.GameAccessibilityService"
        return enabledServices.contains(target, ignoreCase = true) ||
            enabledServices.contains(shortTarget, ignoreCase = true)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScreenAgentRoot(
    viewModel: MainViewModel,
    onRequestAccessibility: () -> Unit,
    onRequestOverlay: () -> Unit,
    onRequestNotifications: () -> Unit,
    onStartOverlayService: () -> Unit,
    onStopOverlayService: () -> Unit
) {
    val runtime by viewModel.runtimeState.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val simResults by viewModel.simResults.collectAsState()
    var tabIndex by rememberSaveable { mutableIntStateOf(0) }

    Scaffold(
        containerColor = BgDark,
        topBar = {
            TopAppBar(
                title = { Text("ScreenAgent • Vision Game Bot", color = TextPrimary) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SurfaceDark)
            )
        },
        bottomBar = {
            NavigationBar(containerColor = SurfaceDark) {
                NavigationBarItem(
                    selected = tabIndex == 0,
                    onClick = { tabIndex = 0 },
                    icon = { Icon(Icons.Default.Home, contentDescription = null) },
                    label = { Text("Launchpad") }
                )
                NavigationBarItem(
                    selected = tabIndex == 1,
                    onClick = { tabIndex = 1 },
                    icon = { Icon(Icons.Default.Tune, contentDescription = null) },
                    label = { Text("Calibrate") }
                )
                NavigationBarItem(
                    selected = tabIndex == 2,
                    onClick = { tabIndex = 2 },
                    icon = { Icon(Icons.Default.Science, contentDescription = null) },
                    label = { Text("Sim & Guide") }
                )
            }
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding)) {
            when (tabIndex) {
                0 -> LaunchpadScreen(
                    runtime = runtime,
                    settings = settings,
                    viewModel = viewModel,
                    onRequestAccessibility = onRequestAccessibility,
                    onRequestOverlay = onRequestOverlay,
                    onRequestNotifications = onRequestNotifications,
                    onStartOverlayService = onStartOverlayService,
                    onStopOverlayService = onStopOverlayService
                )

                1 -> CalibrationScreen(
                    settings = settings,
                    viewModel = viewModel
                )

                else -> GuideAndSimScreen(
                    simResults = simResults,
                    onRunSimulator = { viewModel.runCvSimulator() }
                )
            }
        }
    }
}
