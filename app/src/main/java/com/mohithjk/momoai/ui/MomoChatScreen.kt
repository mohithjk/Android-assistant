package com.mohithjk.momoai.ui

import android.os.Build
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.mohithjk.momoai.data.ChatMessageEntity
import com.mohithjk.momoai.voice.VoicePhase
import org.json.JSONArray

private val QUICK_CHIPS = listOf(
    "Make Momo dance",
    "Open Spotify",
    "Flashlight on",
    "Remind me in 1 minute to stretch",
    "Run Study Mode",
    "Read screen",
)

@Composable
fun MomoChatScreen(vm: MomoViewModel) {
    val messages by vm.messages.collectAsState()
    val settings by vm.settings.collectAsState()
    val voiceState by vm.voiceState.collectAsState()
    val catSnap by vm.catSnapshot.collectAsState()

    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val ctx = LocalContext.current

    val imageLoader = remember {
        ImageLoader.Builder(ctx)
            .components {
                if (Build.VERSION.SDK_INT >= 28) add(ImageDecoderDecoder.Factory())
            }
            .build()
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MomoColors.Canvas)
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(12.dp))

        // Animated Cat Preview Header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MomoColors.Card)
                .border(1.dp, MomoColors.Rule, RoundedCornerShape(16.dp))
                .padding(12.dp),
        ) {
            AsyncImage(
                model = catSnap.animState.assetUri(),
                imageLoader = imageLoader,
                contentDescription = "Momo preview",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MomoColors.Sheet),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Momo AI", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = MomoColors.InkPrimary)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(MomoColors.VioletDim)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = settings.provider.id.uppercase(),
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MomoColors.Violet,
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = voiceState.statusText,
                    fontSize = 12.sp,
                    color = if (voiceState.phase == VoicePhase.LISTENING) MomoColors.Mint else MomoColors.InkSecondary,
                )
            }
            // Language Pill (EN / HI)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(MomoColors.CardElevated)
                    .border(1.dp, MomoColors.Rule, RoundedCornerShape(8.dp))
                    .clickable { vm.toggleLanguage() }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text(
                    text = if (settings.language.startsWith("hi")) "HI" else "EN",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = MomoColors.Violet,
                )
            }
            IconButton(onClick = { vm.stopSpeaking() }) {
                Icon(Icons.Default.VolumeOff, contentDescription = "Mute TTS", tint = MomoColors.InkSecondary)
            }
            IconButton(onClick = { vm.clearChat() }) {
                Icon(Icons.Default.DeleteOutline, contentDescription = "Clear Chat", tint = MomoColors.InkSecondary)
            }
        }

        if (voiceState.phase == VoicePhase.LISTENING) {
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { voiceState.rmsLevel.coerceIn(0.05f, 1f) },
                color = MomoColors.Mint,
                trackColor = MomoColors.Card,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(4.dp)),
            )
        }

        Spacer(Modifier.height(8.dp))

        // Quick-Action Chips
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            QUICK_CHIPS.forEach { chip ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(MomoColors.Card)
                        .border(1.dp, MomoColors.Rule, RoundedCornerShape(999.dp))
                        .clickable { vm.sendTextPrompt(chip) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(chip, fontSize = 12.sp, color = MomoColors.InkSecondary)
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Chat Feed
        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 8.dp),
            modifier = Modifier.weight(1f),
        ) {
            items(messages, key = { it.id }) { msg ->
                ChatBubble(msg)
            }
        }

        // Composer + Push-to-Talk Mic Bar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
        ) {
            val isListening = voiceState.phase == VoicePhase.LISTENING
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(if (isListening) MomoColors.Mint else MomoColors.Violet)
                    .clickable { vm.toggleMic() },
            ) {
                Icon(
                    imageVector = if (isListening) Icons.Default.Stop else Icons.Default.Mic,
                    contentDescription = "Voice Input",
                    tint = MomoColors.Canvas,
                )
            }

            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = { Text("Ask Momo anything...", color = MomoColors.InkMuted, fontSize = 13.sp) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MomoColors.Violet,
                    unfocusedBorderColor = MomoColors.Rule,
                    focusedContainerColor = MomoColors.Card,
                    unfocusedContainerColor = MomoColors.Card,
                    focusedTextColor = MomoColors.InkPrimary,
                    unfocusedTextColor = MomoColors.InkPrimary,
                ),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.weight(1f),
            )

            IconButton(
                onClick = {
                    val text = input.trim()
                    if (text.isNotEmpty()) {
                        input = ""
                        vm.sendTextPrompt(text)
                    }
                },
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MomoColors.CardElevated),
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = MomoColors.Violet)
            }
        }
    }
}

@Composable
private fun ChatBubble(msg: ChatMessageEntity) {
    val isUser = msg.role == "user"
    val toolBadges = remember(msg.toolCallJson) {
        if (msg.toolCallJson.isNullOrBlank()) emptyList()
        else runCatching {
            val arr = JSONArray(msg.toolCallJson)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                "${o.optString("tool")}: ${o.optString("summary")}"
            }
        }.getOrDefault(emptyList())
    }

    Row(
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 310.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(if (isUser) MomoColors.VioletDim else MomoColors.Card)
                .border(
                    1.dp,
                    if (isUser) MomoColors.Violet.copy(alpha = 0.5f) else MomoColors.Rule,
                    RoundedCornerShape(16.dp),
                )
                .padding(12.dp),
        ) {
            Text(
                text = if (isUser) "YOU · ${msg.source.uppercase()}" else "MOMO · ${msg.source.uppercase()}",
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                color = if (isUser) MomoColors.Violet else MomoColors.Mint,
            )
            Spacer(Modifier.height(4.dp))
            Text(msg.content, fontSize = 14.sp, color = MomoColors.InkPrimary)
            if (toolBadges.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                toolBadges.forEach { badge ->
                    Box(
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MomoColors.Sheet)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(badge, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = MomoColors.Amber)
                    }
                }
            }
        }
    }
}
