package com.mohithjk.momoai.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mohithjk.momoai.actions.MomoAccessibilityService
import com.mohithjk.momoai.data.LlmProvider
import com.mohithjk.momoai.data.SttMode

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsPermissionsScreen(vm: MomoViewModel) {
    val settings by vm.settings.collectAsState()
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var refreshTick by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        refreshTick++
    }

    // Re-evaluate live permission state whenever screen resumes
    val overlayGranted = remember(refreshTick) { Settings.canDrawOverlays(ctx) }
    val micGranted = remember(refreshTick) {
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
    val notifGranted = remember(refreshTick) {
        if (Build.VERSION.SDK_INT >= 33) {
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else true
    }
    val a11yGranted = remember(refreshTick) { MomoAccessibilityService.isEnabled() }
    val batteryIgnored = remember(refreshTick) {
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        pm?.isIgnoringBatteryOptimizations(ctx.packageName) == true
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(MomoColors.Canvas)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Text("SYSTEM // PERMISSIONS CHECKLIST", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = MomoColors.Violet)
        Text("Permissions & Setup", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MomoColors.InkPrimary)

        PermissionRow(
            title = "Overlay Permission (Display over apps)",
            subtitle = "Required for floating Momo cat & status pill",
            granted = overlayGranted,
            onAction = {
                ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
            },
        )
        PermissionRow(
            title = "Microphone",
            subtitle = "Voice capture via SpeechRecognizer or Groq Whisper",
            granted = micGranted,
            onAction = { permLauncher.launch(Manifest.permission.RECORD_AUDIO) },
        )
        PermissionRow(
            title = "Notifications",
            subtitle = "Required for foreground service & due reminders",
            granted = notifGranted,
            onAction = {
                if (Build.VERSION.SDK_INT >= 33) {
                    permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
        )
        PermissionRow(
            title = "Accessibility Service",
            subtitle = "Optional: Read screen text & tap buttons by voice",
            granted = a11yGranted,
            onAction = { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
        )
        @SuppressLint("BatteryLife")
        PermissionRow(
            title = "Battery Optimization Ignore",
            subtitle = "Keeps floating cat & reminders reliable in background",
            granted = batteryIgnored,
            onAction = {
                val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
                ctx.startActivity(i)
            },
        )

        Spacer(Modifier.height(4.dp))
        Text("BRAIN // AI PROVIDERS & VOICE", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = MomoColors.Violet)
        Text("AI & Speech Configuration", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MomoColors.InkPrimary)

        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MomoColors.Card)
                .border(1.dp, MomoColors.Rule, RoundedCornerShape(16.dp))
                .padding(14.dp),
        ) {
            Text("Active LLM Provider (falls back offline if blank)", fontSize = 12.sp, color = MomoColors.InkSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LlmProvider.entries.forEach { prov ->
                    val selected = settings.provider == prov
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) MomoColors.VioletDim else MomoColors.CardElevated)
                            .border(1.dp, if (selected) MomoColors.Violet else MomoColors.Rule, RoundedCornerShape(10.dp))
                            .clickable { vm.updateSettings { it.copy(provider = prov) } }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(prov.label, fontSize = 12.sp, color = if (selected) MomoColors.Violet else MomoColors.InkPrimary)
                    }
                }
            }

            OutlinedTextField(
                value = settings.groqApiKey,
                onValueChange = { v -> vm.updateSettings { it.copy(groqApiKey = v) } },
                label = { Text("Groq API Key (gsk_...)", fontSize = 12.sp) },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                colors = fieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = settings.groqModel,
                onValueChange = { v -> vm.updateSettings { it.copy(groqModel = v) } },
                label = { Text("Groq Model", fontSize = 12.sp) },
                singleLine = true,
                colors = fieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )

            if (settings.provider == LlmProvider.OPENAI) {
                OutlinedTextField(
                    value = settings.openaiApiKey,
                    onValueChange = { v -> vm.updateSettings { it.copy(openaiApiKey = v) } },
                    label = { Text("OpenAI API Key", fontSize = 12.sp) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (settings.provider == LlmProvider.GEMINI) {
                OutlinedTextField(
                    value = settings.geminiApiKey,
                    onValueChange = { v -> vm.updateSettings { it.copy(geminiApiKey = v) } },
                    label = { Text("Gemini API Key", fontSize = 12.sp) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (settings.provider == LlmProvider.CUSTOM) {
                OutlinedTextField(
                    value = settings.customServerUrl,
                    onValueChange = { v -> vm.updateSettings { it.copy(customServerUrl = v) } },
                    label = { Text("Ollama / Custom Chat Completions URL", fontSize = 12.sp) },
                    singleLine = true,
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = settings.customModel,
                    onValueChange = { v -> vm.updateSettings { it.copy(customModel = v) } },
                    label = { Text("Custom Model Name", fontSize = 12.sp) },
                    singleLine = true,
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // STT Mode selector
            Text("Speech-to-Text Engine", fontSize = 12.sp, color = MomoColors.InkSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SttMode.entries.forEach { mode ->
                    val selected = settings.sttMode == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) MomoColors.VioletDim else MomoColors.CardElevated)
                            .border(1.dp, if (selected) MomoColors.Violet else MomoColors.Rule, RoundedCornerShape(10.dp))
                            .clickable { vm.updateSettings { it.copy(sttMode = mode) } }
                            .padding(10.dp),
                    ) {
                        Text(mode.label, fontSize = 11.sp, color = if (selected) MomoColors.Violet else MomoColors.InkPrimary)
                    }
                }
            }

            // TTS controls
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Spoken TTS Replies", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MomoColors.InkPrimary)
                    Text("Speak Momo replies aloud via Android TTS", fontSize = 12.sp, color = MomoColors.InkSecondary)
                }
                Switch(
                    checked = settings.ttsEnabled,
                    onCheckedChange = { on -> vm.updateSettings { it.copy(ttsEnabled = on) } },
                    colors = SwitchDefaults.colors(checkedThumbColor = MomoColors.Canvas, checkedTrackColor = MomoColors.Mint),
                )
            }

            Text("TTS Speed: ${String.format(java.util.Locale.US, "%.2f", settings.ttsRate)}x", fontSize = 12.sp, color = MomoColors.InkSecondary)
            Slider(
                value = settings.ttsRate,
                onValueChange = { v -> vm.updateSettings { it.copy(ttsRate = v) } },
                valueRange = 0.7f..1.5f,
                colors = SliderDefaults.colors(thumbColor = MomoColors.Violet, activeTrackColor = MomoColors.Violet),
            )
            Text("TTS Pitch: ${String.format(java.util.Locale.US, "%.2f", settings.ttsPitch)}", fontSize = 12.sp, color = MomoColors.InkSecondary)
            Slider(
                value = settings.ttsPitch,
                onValueChange = { v -> vm.updateSettings { it.copy(ttsPitch = v) } },
                valueRange = 0.7f..1.4f,
                colors = SliderDefaults.colors(thumbColor = MomoColors.Violet, activeTrackColor = MomoColors.Violet),
            )
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun PermissionRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    onAction: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MomoColors.Card)
            .border(1.dp, if (granted) MomoColors.Mint.copy(alpha = 0.4f) else MomoColors.Rule, RoundedCornerShape(14.dp))
            .padding(14.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MomoColors.InkPrimary)
            Text(subtitle, fontSize = 12.sp, color = MomoColors.InkSecondary)
        }
        Button(
            onClick = onAction,
            enabled = !granted,
            colors = ButtonDefaults.buttonColors(
                containerColor = MomoColors.Violet,
                contentColor = MomoColors.Canvas,
                disabledContainerColor = MomoColors.CardElevated,
                disabledContentColor = MomoColors.Mint,
            ),
        ) {
            Text(if (granted) "Granted" else "Grant", fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}
