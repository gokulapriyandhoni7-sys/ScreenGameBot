package com.screenbot.gameagent.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Launch
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.screenbot.gameagent.data.AppSettingsSnapshot
import com.screenbot.gameagent.model.BotRuntimeState
import com.screenbot.gameagent.model.CustomRuleProfile
import com.screenbot.gameagent.model.GameProfileId
import com.screenbot.gameagent.model.NormPoint
import com.screenbot.gameagent.model.NormRect
import com.screenbot.gameagent.model.RuleActionType
import com.screenbot.gameagent.model.RuleConditionType
import com.screenbot.gameagent.model.VisionAiProvider
import com.screenbot.gameagent.model.VisionRule
import com.screenbot.gameagent.service.AgentController
import com.screenbot.gameagent.ui.theme.AmberWarning
import com.screenbot.gameagent.ui.theme.BgDark
import com.screenbot.gameagent.ui.theme.CyanSecondary
import com.screenbot.gameagent.ui.theme.MintPrimary
import com.screenbot.gameagent.ui.theme.RedDanger
import com.screenbot.gameagent.ui.theme.SurfaceDark
import com.screenbot.gameagent.ui.theme.SurfaceVariantDark
import com.screenbot.gameagent.ui.theme.TextMuted
import com.screenbot.gameagent.ui.theme.TextPrimary
import java.util.UUID
import kotlin.math.roundToInt

@Composable
fun LaunchpadScreen(
    runtime: BotRuntimeState,
    settings: AppSettingsSnapshot,
    viewModel: MainViewModel,
    onRequestAccessibility: () -> Unit,
    onRequestOverlay: () -> Unit,
    onRequestNotifications: () -> Unit,
    onStartOverlayService: () -> Unit,
    onStopOverlayService: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Setup & Permissions",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    PermissionRow(
                        label = "Accessibility Touch Controller",
                        granted = runtime.isAccessibilityConnected,
                        onGrant = onRequestAccessibility
                    )
                    PermissionRow(
                        label = "Draw Over Other Apps (Floating HUD)",
                        granted = runtime.hasOverlayPermission,
                        onGrant = onRequestOverlay
                    )
                    PermissionRow(
                        label = "Foreground Notification Permission",
                        granted = runtime.hasNotificationPermission,
                        onGrant = onRequestNotifications
                    )
                }
            }
        }

        item {
            val readyForLaunch = runtime.isAccessibilityConnected && runtime.hasOverlayPermission
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceVariantDark),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(
                    1.dp,
                    if (runtime.isServiceRunning) MintPrimary.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.08f)
                )
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (runtime.isServiceRunning) "Vision Overlay Running" else "Ready to Launch",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (runtime.isServiceRunning) MintPrimary else TextPrimary
                            )
                            Text(
                                text = runtime.statusMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted
                            )
                        }
                        if (runtime.isServiceRunning) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(MintPrimary.copy(alpha = 0.16f))
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    "${runtime.fps.toInt()} FPS • ${runtime.processLatencyMs}ms",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MintPrimary
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        if (!runtime.isServiceRunning) {
                            Button(
                                onClick = onStartOverlayService,
                                enabled = readyForLaunch,
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = MintPrimary, contentColor = BgDark)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(if (readyForLaunch) "Start Floating Controller" else "Grant Permissions Above")
                            }
                        } else {
                            Button(
                                onClick = { AgentController.togglePlaying() },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (runtime.isPlaying) AmberWarning else MintPrimary,
                                    contentColor = BgDark
                                )
                            ) {
                                Icon(if (runtime.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(if (runtime.isPlaying) "Pause Auto-Play" else "Resume Auto-Play")
                            }
                            OutlinedButton(
                                onClick = onStopOverlayService,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = RedDanger),
                                border = BorderStroke(1.dp, RedDanger.copy(alpha = 0.6f))
                            ) {
                                Icon(Icons.Default.Stop, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Stop")
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Auto-switch profile when opening a game",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                        Switch(
                            checked = settings.autoSwitchByPackage,
                            onCheckedChange = { viewModel.setAutoSwitchByPackage(it) }
                        )
                    }
                }
            }
        }

        item {
            Text(
                "Game Profiles (Single-Player & Offline)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
        }

        items(GameProfileId.entries) { profile ->
            val selected = settings.selectedProfile == profile
            val installed = profile.knownPackages.any { viewModel.isPackageInstalled(it) }
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (selected) SurfaceVariantDark else SurfaceDark
                ),
                border = BorderStroke(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = if (selected) MintPrimary else Color.White.copy(alpha = 0.06f)
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { viewModel.selectProfile(profile) }
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                profile.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) MintPrimary else TextPrimary
                            )
                            if (selected) {
                                Text(
                                    "ACTIVE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = BgDark,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(MintPrimary)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            profile.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                        if (profile == GameProfileId.TRAFFIC_RIDER) {
                            Text(
                                "Requires Controls -> Buttons (Touch) in Traffic Rider settings",
                                style = MaterialTheme.typography.labelSmall,
                                color = AmberWarning
                            )
                        }
                    }

                    if (installed) {
                        IconButton(onClick = {
                            viewModel.selectProfile(profile)
                            viewModel.launchGamePackage(profile.knownPackages)
                        }) {
                            Icon(Icons.AutoMirrored.Filled.Launch, contentDescription = "Open game", tint = CyanSecondary)
                        }
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Shield, contentDescription = null, tint = CyanSecondary, modifier = Modifier.size(18.dp))
                        Text("Fair-Play & Privacy Scope", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    }
                    Text(
                        "ScreenAgent only performs taps/swipes while running in single-player games or custom rules. Online competitive chess platforms (such as Chess.com or Lichess) are automatically blocked and paused, and UI text/passwords are never read.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                    if (runtime.totalActionsExecuted > 0 || runtime.foregroundPackage.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Executed gestures: ${runtime.totalActionsExecuted} • Last: ${runtime.lastActionLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MintPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(label: String, granted: Boolean, onGrant: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(
                imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                contentDescription = null,
                tint = if (granted) MintPrimary else AmberWarning,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(label, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
        }
        if (!granted) {
            TextButton(onClick = onGrant) {
                Text("Enable", color = CyanSecondary)
            }
        } else {
            Text("Ready", style = MaterialTheme.typography.labelMedium, color = MintPrimary)
        }
    }
}

@Composable
fun CalibrationScreen(
    settings: AppSettingsSnapshot,
    viewModel: MainViewModel
) {
    var editingProfile by remember { mutableStateOf(settings.selectedProfile) }
    var showNewProfileDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GameProfileId.entries.forEach { id ->
                FilterChip(
                    selected = editingProfile == id,
                    onClick = { editingProfile = id },
                    label = { Text(id.displayName) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MintPrimary,
                        selectedLabelColor = BgDark
                    )
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (editingProfile) {
                GameProfileId.SUBWAY_SURFERS -> {
                    val cfg = settings.subwayConfig
                    item {
                        SettingsCard("Subway Surfers CV Tuning") {
                            SliderSetting(
                                title = "Obstacle Sensitivity",
                                valueLabel = "${(cfg.sensitivity * 100).roundToInt()}%",
                                value = cfg.sensitivity,
                                range = 0.2f..0.95f
                            ) { viewModel.updateSubwayConfig(cfg.copy(sensitivity = it)) }

                            SliderSetting(
                                title = "Lookahead Top Y",
                                valueLabel = "${(cfg.lookaheadTop * 100).roundToInt()}%",
                                value = cfg.lookaheadTop,
                                range = 0.25f..0.50f
                            ) { viewModel.updateSubwayConfig(cfg.copy(lookaheadTop = it)) }

                            SliderSetting(
                                title = "Lookahead Bottom Y",
                                valueLabel = "${(cfg.lookaheadBottom * 100).roundToInt()}%",
                                value = cfg.lookaheadBottom,
                                range = 0.55f..0.82f
                            ) { viewModel.updateSubwayConfig(cfg.copy(lookaheadBottom = it)) }

                            SliderSetting(
                                title = "Swipe Cooldown",
                                valueLabel = "${cfg.actionCooldownMs} ms",
                                value = cfg.actionCooldownMs.toFloat(),
                                range = 120f..500f
                            ) { viewModel.updateSubwayConfig(cfg.copy(actionCooldownMs = it.toLong())) }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Auto-tap green Play button when idle", color = TextPrimary, style = MaterialTheme.typography.bodySmall)
                                Switch(
                                    checked = cfg.autoRestart,
                                    onCheckedChange = { viewModel.updateSubwayConfig(cfg.copy(autoRestart = it)) }
                                )
                            }
                        }
                    }
                }

                GameProfileId.TEMPLE_RUN -> {
                    val cfg = settings.templeConfig
                    item {
                        SettingsCard("Temple Run CV Tuning") {
                            Text(
                                "Note: 90° turns, jumps, and slides use swipe gestures. Slight lateral tilt shifting remains manual on unrooted Android devices.",
                                style = MaterialTheme.typography.bodySmall,
                                color = AmberWarning
                            )
                            SliderSetting(
                                title = "90° Turn Sensitivity",
                                valueLabel = "${(cfg.turnSensitivity * 100).roundToInt()}%",
                                value = cfg.turnSensitivity,
                                range = 0.2f..0.95f
                            ) { viewModel.updateTempleConfig(cfg.copy(turnSensitivity = it)) }

                            SliderSetting(
                                title = "Root / Branch Sensitivity",
                                valueLabel = "${(cfg.obstacleSensitivity * 100).roundToInt()}%",
                                value = cfg.obstacleSensitivity,
                                range = 0.2f..0.95f
                            ) { viewModel.updateTempleConfig(cfg.copy(obstacleSensitivity = it)) }

                            SliderSetting(
                                title = "Swipe Cooldown",
                                valueLabel = "${cfg.actionCooldownMs} ms",
                                value = cfg.actionCooldownMs.toFloat(),
                                range = 150f..600f
                            ) { viewModel.updateTempleConfig(cfg.copy(actionCooldownMs = it.toLong())) }
                        }
                    }
                }

                GameProfileId.TRAFFIC_RIDER -> {
                    val cfg = settings.trafficConfig
                    item {
                        SettingsCard("Traffic Rider CV & Touch Button Mapping") {
                            Text(
                                "Important: Switch Traffic Rider Settings -> Controls -> Buttons before running.",
                                style = MaterialTheme.typography.bodySmall,
                                color = AmberWarning
                            )
                            SliderSetting(
                                title = "Traffic Threat Sensitivity",
                                valueLabel = "${(cfg.threatSensitivity * 100).roundToInt()}%",
                                value = cfg.threatSensitivity,
                                range = 0.2f..0.95f
                            ) { viewModel.updateTrafficConfig(cfg.copy(threatSensitivity = it)) }

                            SliderSetting(
                                title = "Steer Button Hold Duration",
                                valueLabel = "${cfg.steerHoldMs} ms",
                                value = cfg.steerHoldMs.toFloat(),
                                range = 80f..450f
                            ) { viewModel.updateTrafficConfig(cfg.copy(steerHoldMs = it.toLong())) }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Auto-hold Throttle when lane is clear", color = TextPrimary, style = MaterialTheme.typography.bodySmall)
                                Switch(
                                    checked = cfg.autoThrottle,
                                    onCheckedChange = { viewModel.updateTrafficConfig(cfg.copy(autoThrottle = it)) }
                                )
                            }

                            PointCalibrator("Left Steer Button", cfg.leftBtn) {
                                viewModel.updateTrafficConfig(cfg.copy(leftBtn = it))
                            }
                            PointCalibrator("Right Steer Button", cfg.rightBtn) {
                                viewModel.updateTrafficConfig(cfg.copy(rightBtn = it))
                            }
                            PointCalibrator("Brake Button", cfg.brakeBtn) {
                                viewModel.updateTrafficConfig(cfg.copy(brakeBtn = it))
                            }
                            PointCalibrator("Throttle Button", cfg.throttleBtn) {
                                viewModel.updateTrafficConfig(cfg.copy(throttleBtn = it))
                            }
                        }
                    }
                }

                GameProfileId.CUSTOM_RULES -> {
                    val customProfiles = settings.customProfiles
                    val activeCustom = customProfiles.firstOrNull { it.id == settings.selectedCustomProfileId }
                        ?: customProfiles.first()

                    item {
                        SettingsCard("Custom Game Rule Profiles") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                customProfiles.forEach { p ->
                                    FilterChip(
                                        selected = p.id == activeCustom.id,
                                        onClick = { viewModel.selectCustomProfile(p.id) },
                                        label = { Text(p.name) }
                                    )
                                }
                                IconButton(onClick = { showNewProfileDialog = true }) {
                                    Icon(Icons.Default.Add, contentDescription = "New rule profile", tint = MintPrimary)
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Editing: ${activeCustom.name}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = CyanSecondary
                                )
                                Row {
                                    TextButton(onClick = {
                                        val newRule = VisionRule(
                                            id = "r_${UUID.randomUUID().toString().take(6)}",
                                            name = "Zone ${activeCustom.rules.size + 1}"
                                        )
                                        viewModel.updateCustomProfile(
                                            activeCustom.copy(rules = activeCustom.rules + newRule)
                                        )
                                    }) {
                                        Text("+ Add Rule", color = MintPrimary)
                                    }
                                    if (customProfiles.size > 1) {
                                        IconButton(onClick = { viewModel.deleteCustomProfile(activeCustom.id) }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete profile", tint = RedDanger)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    items(activeCustom.rules, key = { it.id }) { rule ->
                        CustomRuleCard(
                            rule = rule,
                            onUpdate = { updatedRule ->
                                val newList = activeCustom.rules.map { if (it.id == updatedRule.id) updatedRule else it }
                                viewModel.updateCustomProfile(activeCustom.copy(rules = newList))
                            },
                            onDelete = {
                                val newList = activeCustom.rules.filterNot { it.id == rule.id }
                                viewModel.updateCustomProfile(activeCustom.copy(rules = newList))
                            }
                        )
                    }
                }

                GameProfileId.VISION_AI -> {
                    val vCfg = settings.visionAiConfig
                    item {
                        var showApiKey by remember { mutableStateOf(false) }
                        SettingsCard("Vision AI (VLM) Configuration") {
                            Text(
                                "Best for slower single-player puzzle, card, or turn-based games (1–2s per step). Not suitable for real-time runners or competitive multiplayer.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                VisionAiProvider.entries.forEach { provider ->
                                    FilterChip(
                                        selected = vCfg.provider == provider,
                                        onClick = {
                                            viewModel.updateVisionAiConfig(
                                                vCfg.copy(
                                                    provider = provider,
                                                    endpointUrl = provider.defaultEndpoint,
                                                    modelName = provider.defaultModel
                                                )
                                            )
                                        },
                                        label = { Text(provider.label) }
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = vCfg.endpointUrl,
                                onValueChange = { viewModel.updateVisionAiConfig(vCfg.copy(endpointUrl = it)) },
                                label = { Text("Endpoint URL") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = vCfg.modelName,
                                onValueChange = { viewModel.updateVisionAiConfig(vCfg.copy(modelName = it)) },
                                label = { Text("Model Name") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = vCfg.apiKey,
                                onValueChange = { viewModel.updateVisionAiConfig(vCfg.copy(apiKey = it)) },
                                label = { Text("API Key (stored locally)") },
                                singleLine = true,
                                visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { showApiKey = !showApiKey }) {
                                        Icon(
                                            if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                            contentDescription = "Toggle key visibility"
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = vCfg.gameHint,
                                onValueChange = { viewModel.updateVisionAiConfig(vCfg.copy(gameHint = it)) },
                                label = { Text("Single-Player Game Context Hint") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            SliderSetting(
                                title = "Minimum Capture Interval",
                                valueLabel = "${vCfg.intervalMs} ms",
                                value = vCfg.intervalMs.toFloat(),
                                range = 800f..5000f
                            ) { viewModel.updateVisionAiConfig(vCfg.copy(intervalMs = it.toLong())) }
                        }
                    }
                }
            }
        }
    }

    if (showNewProfileDialog) {
        var name by remember { mutableStateOf("") }
        var pkg by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewProfileDialog = false },
            title = { Text("New Custom Game Profile") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Profile Name (e.g. Piano Tiles)") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = pkg,
                        onValueChange = { pkg = it },
                        label = { Text("Optional Android Package ID") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.addCustomProfile(name, pkg)
                    showNewProfileDialog = false
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewProfileDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun CustomRuleCard(
    rule: VisionRule,
    onUpdate: (VisionRule) -> Unit,
    onDelete: () -> Unit
) {
    SettingsCard(title = rule.name) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Rule Enabled", color = TextPrimary, style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = rule.enabled, onCheckedChange = { onUpdate(rule.copy(enabled = it)) })
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete rule", tint = RedDanger)
                }
            }
        }

        OutlinedTextField(
            value = rule.name,
            onValueChange = { onUpdate(rule.copy(name = it)) },
            label = { Text("Rule Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Text("Condition", style = MaterialTheme.typography.labelMedium, color = TextMuted)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            RuleConditionType.entries.forEach { cond ->
                FilterChip(
                    selected = rule.condition == cond,
                    onClick = { onUpdate(rule.copy(condition = cond)) },
                    label = { Text(cond.label) }
                )
            }
        }

        if (rule.condition == RuleConditionType.COLOR_MATCH || rule.condition == RuleConditionType.COLOR_MISMATCH) {
            OutlinedTextField(
                value = rule.targetColorHex,
                onValueChange = { onUpdate(rule.copy(targetColorHex = it)) },
                label = { Text("Target Color Hex (e.g. #151515)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        SliderSetting(
            title = "Trigger Threshold",
            valueLabel = "${(rule.threshold * 100).roundToInt()}%",
            value = rule.threshold,
            range = 0.05f..0.95f
        ) { onUpdate(rule.copy(threshold = it)) }

        Text("Watch Zone (ROI %)", style = MaterialTheme.typography.labelMedium, color = TextMuted)
        SliderSetting("Left", "${(rule.roi.left * 100).roundToInt()}%", rule.roi.left, 0f..0.95f) {
            onUpdate(rule.copy(roi = rule.roi.copy(left = it)))
        }
        SliderSetting("Top", "${(rule.roi.top * 100).roundToInt()}%", rule.roi.top, 0f..0.95f) {
            onUpdate(rule.copy(roi = rule.roi.copy(top = it)))
        }
        SliderSetting("Right", "${(rule.roi.right * 100).roundToInt()}%", rule.roi.right, 0.05f..1f) {
            onUpdate(rule.copy(roi = rule.roi.copy(right = it)))
        }
        SliderSetting("Bottom", "${(rule.roi.bottom * 100).roundToInt()}%", rule.roi.bottom, 0.05f..1f) {
            onUpdate(rule.copy(roi = rule.roi.copy(bottom = it)))
        }

        Text("Gesture Action", style = MaterialTheme.typography.labelMedium, color = TextMuted)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            RuleActionType.entries.forEach { act ->
                FilterChip(
                    selected = rule.actionType == act,
                    onClick = { onUpdate(rule.copy(actionType = act)) },
                    label = { Text(act.label) }
                )
            }
        }

        if (rule.actionType != RuleActionType.TAP_ROI_CENTER) {
            PointCalibrator("Action Start Point", rule.targetPoint) {
                onUpdate(rule.copy(targetPoint = it))
            }
        }
        if (rule.actionType == RuleActionType.SWIPE) {
            PointCalibrator("Swipe End Point", rule.swipeEndPoint) {
                onUpdate(rule.copy(swipeEndPoint = it))
            }
        }

        SliderSetting("Cooldown", "${rule.cooldownMs} ms", rule.cooldownMs.toFloat(), 60f..3000f) {
            onUpdate(rule.copy(cooldownMs = it.toLong()))
        }
    }
}

@Composable
fun GuideAndSimScreen(
    simResults: List<SimScenarioResult>,
    onRunSimulator: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceVariantDark),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Science, contentDescription = null, tint = MintPrimary)
                        Text(
                            "On-Device CV Engine Self-Test",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                    }
                    Text(
                        "Verify the real-time obstacle detectors and touch decision outputs against synthetic game scenes before launching a game.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                    Button(
                        onClick = onRunSimulator,
                        colors = ButtonDefaults.buttonColors(containerColor = MintPrimary, contentColor = BgDark)
                    ) {
                        Text("Run CV Verification Suite")
                    }
                }
            }
        }

        items(simResults) { res ->
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, CyanSecondary.copy(alpha = 0.25f))
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        bitmap = res.previewBitmap.asImageBitmap(),
                        contentDescription = res.title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .width(96.dp)
                            .aspectRatio(res.previewBitmap.width.toFloat() / res.previewBitmap.height.toFloat())
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(8.dp))
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(res.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = TextPrimary)
                        Text(res.subtitle, style = MaterialTheme.typography.bodySmall, color = TextMuted)
                        Text(
                            "Action: ${res.decision.action.label} (${res.latencyUs} µs)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MintPrimary
                        )
                        Text(
                            res.decision.statusSummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = CyanSecondary
                        )
                    }
                }
            }
        }

        item {
            SettingsCard("Quick Setup Guide") {
                GuideStep(
                    "1. Enable Accessibility on Android 13 / 14 / 15",
                    "If 'ScreenAgent Touch Controller' is greyed out in Accessibility Settings after installing a debug APK, open Android Settings -> Apps -> ScreenAgent -> top-right menu (⋮) -> 'Allow restricted settings', then enable Accessibility."
                )
                GuideStep(
                    "2. Traffic Rider Settings",
                    "Open Traffic Rider -> Settings -> Controls -> choose 'Buttons' (Touch) instead of Tilt. Use Calibration -> Traffic Rider to align button X/Y coordinates if your screen aspect ratio differs."
                )
                GuideStep(
                    "3. Subway Surfers & Temple Run",
                    "Keep HUD ON at first so you can see the Green (safe), Amber (caution), Red (danger), and Cyan (action arrow) overlays directly over the game and tune Sensitivity sliders if needed."
                )
                GuideStep(
                    "4. Any Single-Player Game",
                    "Use Custom Rules for high-speed color/contrast triggers (like Piano Tiles or obstacle jumpers), or Vision AI mode with your own Gemini/OpenAI API key for slower turn-based puzzle games."
                )
            }
        }
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = TextPrimary)
            content()
        }
    }
}

@Composable
private fun SliderSetting(
    title: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
            Text(valueLabel, style = MaterialTheme.typography.labelMedium, color = CyanSecondary)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = MintPrimary, activeTrackColor = MintPrimary)
        )
    }
}

@Composable
private fun PointCalibrator(label: String, point: NormPoint, onChange: (NormPoint) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(SurfaceVariantDark.copy(alpha = 0.6f))
            .padding(10.dp)
    ) {
        Text(
            "$label (${(point.x * 100).roundToInt()}%, ${(point.y * 100).roundToInt()}%)",
            style = MaterialTheme.typography.labelMedium,
            color = CyanSecondary
        )
        SliderSetting("X", "${(point.x * 100).roundToInt()}%", point.x, 0.03f..0.97f) {
            onChange(point.copy(x = it))
        }
        SliderSetting("Y", "${(point.y * 100).roundToInt()}%", point.y, 0.05f..0.97f) {
            onChange(point.copy(y = it))
        }
    }
}

@Composable
private fun GuideStep(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MintPrimary, fontWeight = FontWeight.SemiBold)
        Text(body, style = MaterialTheme.typography.bodySmall, color = TextMuted)
    }
}
