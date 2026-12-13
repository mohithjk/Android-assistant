package com.mohithjk.momoai.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.ImageDecoderDecoder

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OverlayCatScreen(vm: MomoViewModel) {
    val settings by vm.settings.collectAsState()
    val catSnap by vm.catSnapshot.collectAsState()
    val ctx = LocalContext.current

    val imageLoader = remember {
        ImageLoader.Builder(ctx)
            .components {
                if (Build.VERSION.SDK_INT >= 28) add(ImageDecoderDecoder.Factory())
            }
            .build()
    }

    val testBehaviors = listOf(
        "dance" to "Dance",
        "jump" to "Jump",
        "angry" to "Angry",
        "siu" to "Siu!",
        "coffee" to "Drink Coffee",
        "read" to "Read Book",
        "sleep" to "Sleep",
        "reset_position" to "Reset Pos",
    )

    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(MomoColors.Canvas)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Text("COMPANION // SYSTEM_ALERT_WINDOW", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = MomoColors.Violet)
        Text("Floating Overlay & Cat Physics", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MomoColors.InkPrimary)

        // Live Preview Stage
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MomoColors.Card)
                .border(1.dp, MomoColors.Rule, RoundedCornerShape(16.dp))
                .padding(16.dp),
        ) {
            AsyncImage(
                model = catSnap.animState.assetUri(),
                imageLoader = imageLoader,
                contentDescription = "Momo Preview",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(settings.catSizeDp.dp)
                    .alpha(settings.catOpacity),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "STATE: ${catSnap.animState.label.uppercase()} · TEMPER: ${catSnap.temperLevel}/2",
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                color = MomoColors.Mint,
            )
            Spacer(Modifier.height(12.dp))

            val canOverlay = Settings.canDrawOverlays(ctx)
            Button(
                onClick = {
                    if (!canOverlay) {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${ctx.packageName}"),
                        )
                        ctx.startActivity(intent)
                    } else if (catSnap.overlayRunning) {
                        vm.stopOverlay()
                        vm.updateSettings { it.copy(overlayEnabled = false) }
                    } else {
                        vm.startOverlay()
                        vm.updateSettings { it.copy(overlayEnabled = true) }
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (catSnap.overlayRunning) MomoColors.Coral else MomoColors.Violet,
                    contentColor = MomoColors.Canvas,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = when {
                        !canOverlay -> "Grant Overlay Permission First"
                        catSnap.overlayRunning -> "Stop Floating Cat Overlay"
                        else -> "Launch Floating Cat Overlay"
                    },
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        // Size & Opacity Sliders
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MomoColors.Card)
                .border(1.dp, MomoColors.Rule, RoundedCornerShape(16.dp))
                .padding(14.dp),
        ) {
            Text("Cat Size: ${settings.catSizeDp} dp", fontSize = 13.sp, color = MomoColors.InkPrimary)
            Slider(
                value = settings.catSizeDp.toFloat(),
                onValueChange = { v -> vm.updateSettings { it.copy(catSizeDp = v.toInt()) } },
                valueRange = 72f..168f,
                colors = SliderDefaults.colors(thumbColor = MomoColors.Violet, activeTrackColor = MomoColors.Violet),
            )

            Spacer(Modifier.height(6.dp))
            Text("Opacity: ${(settings.catOpacity * 100).toInt()}%", fontSize = 13.sp, color = MomoColors.InkPrimary)
            Slider(
                value = settings.catOpacity,
                onValueChange = { v -> vm.updateSettings { it.copy(catOpacity = v) } },
                valueRange = 0.35f..1.0f,
                colors = SliderDefaults.colors(thumbColor = MomoColors.Violet, activeTrackColor = MomoColors.Violet),
            )

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Media Groove Mode", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MomoColors.InkPrimary)
                    Text("Auto-dance when Spotify or YouTube Music plays", fontSize = 12.sp, color = MomoColors.InkSecondary)
                }
                Switch(
                    checked = settings.mediaGrooveEnabled,
                    onCheckedChange = { on -> vm.updateSettings { it.copy(mediaGrooveEnabled = on) } },
                    colors = SwitchDefaults.colors(checkedThumbColor = MomoColors.Canvas, checkedTrackColor = MomoColors.Mint),
                )
            }
        }

        // Animation Triggers
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MomoColors.Card)
                .border(1.dp, MomoColors.Rule, RoundedCornerShape(16.dp))
                .padding(14.dp),
        ) {
            Text("Test Animations & Physics", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MomoColors.InkPrimary)
            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                testBehaviors.forEach { (key, label) ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(MomoColors.CardElevated)
                            .border(1.dp, MomoColors.Rule, RoundedCornerShape(10.dp))
                            .clickable { vm.triggerCatBehavior(key) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(label, fontSize = 12.sp, color = MomoColors.InkPrimary)
                    }
                }
            }
        }
    }
}
