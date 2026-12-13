package com.mohithjk.momoai.actions

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import com.mohithjk.momoai.brain.ToolExecutionResult
import com.mohithjk.momoai.brain.ToolExecutor
import com.mohithjk.momoai.data.MomoDao
import com.mohithjk.momoai.data.NoteEntity
import com.mohithjk.momoai.data.ReminderEntity
import com.mohithjk.momoai.data.RoutineStep
import com.mohithjk.momoai.overlay.CatController
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID

class AndroidActionExecutor(
    private val context: Context,
    private val dao: MomoDao,
    private val catController: CatController,
) : ToolExecutor {

    override suspend fun execute(toolName: String, args: JSONObject): ToolExecutionResult {
        return try {
            when (toolName) {
                "open_app" -> openApp(args.optString("app_name"))
                "send_whatsapp_message" -> sendWhatsApp(
                    args.optString("contact_or_number"),
                    args.optString("message"),
                )
                "make_call_or_sms" -> makeCallOrSms(
                    args.optString("contact_or_number"),
                    args.optString("mode", "call"),
                    args.optString("message"),
                )
                "set_alarm_or_timer" -> setAlarmOrTimer(args)
                "control_device_settings" -> controlDeviceSettings(
                    args.optString("setting"),
                    args.optString("action_or_value"),
                )
                "control_media" -> controlMedia(args.optString("command"))
                "search_web_or_youtube" -> searchWebOrYoutube(
                    args.optString("query"),
                    args.optString("platform", "web"),
                )
                "manage_notes" -> manageNotes(
                    args.optString("operation", "list"),
                    args.optString("title"),
                    args.optString("content"),
                )
                "schedule_reminder" -> scheduleReminder(
                    args.optString("text"),
                    args.optString("delay_seconds_or_time", "in 5 minutes"),
                )
                "run_routine" -> runRoutine(args.optString("routine_name"))
                "control_cat" -> controlCat(args.optString("behavior", "dance"))
                "screen_assist_action" -> screenAssist(
                    args.optString("action", "read_screen"),
                    args.optString("target_text"),
                )
                else -> ToolExecutionResult(toolName, false, "Unknown tool: $toolName")
            }
        } catch (t: Throwable) {
            ToolExecutionResult(toolName, false, "Action failed: ${t.message ?: t.javaClass.simpleName}")
        }
    }

    // 1. open_app
    private fun openApp(appName: String): ToolExecutionResult {
        val query = appName.trim().lowercase(Locale.ROOT)
        if (query.isBlank()) return ToolExecutionResult("open_app", false, "No app name provided")

        if (query.contains("camera")) {
            val camIntent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return if (tryStartActivity(camIntent)) {
                ToolExecutionResult("open_app", true, "Opened Camera")
            } else {
                ToolExecutionResult("open_app", false, "No camera app available")
            }
        }
        if (query == "settings" || query == "device settings") {
            tryStartActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return ToolExecutionResult("open_app", true, "Opened Android Settings")
        }

        val pm = context.packageManager
        val knownMap = mapOf(
            "whatsapp" to "com.whatsapp",
            "spotify" to "com.spotify.music",
            "youtube" to "com.google.android.youtube",
            "chrome" to "com.android.chrome",
            "gmail" to "com.google.android.gm",
            "maps" to "com.google.android.apps.maps",
            "telegram" to "org.telegram.messenger",
            "instagram" to "com.instagram.android",
            "discord" to "com.discord",
        )
        for ((key, pkg) in knownMap) {
            if (query.contains(key)) {
                pm.getLaunchIntentForPackage(pkg)?.let { launch ->
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (tryStartActivity(launch)) {
                        return ToolExecutionResult("open_app", true, "Opened $key")
                    }
                }
            }
        }

        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL)
        val matched = apps.firstOrNull { ri ->
            val label = ri.loadLabel(pm).toString().lowercase(Locale.ROOT)
            val pkg = ri.activityInfo.packageName.lowercase(Locale.ROOT)
            label == query || label.contains(query) || pkg.contains(query)
        }
        if (matched != null) {
            val pkg = matched.activityInfo.packageName
            val launch = pm.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (tryStartActivity(launch)) {
                    val label = matched.loadLabel(pm).toString()
                    return ToolExecutionResult("open_app", true, "Opened $label")
                }
            }
        }
        return ToolExecutionResult("open_app", false, "Could not find installed app matching '$appName'")
    }

    // 2. send_whatsapp_message
    private fun sendWhatsApp(contactOrNumber: String, message: String): ToolExecutionResult {
        val digits = contactOrNumber.filter { it.isDigit() }
        val text = message.trim()
        if (digits.length >= 7) {
            val waUrl = "https://wa.me/$digits?text=${URLEncoder.encode(text, "UTF-8")}"
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(waUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (tryStartActivity(intent)) {
                return ToolExecutionResult("send_whatsapp_message", true, "Opened WhatsApp chat for $contactOrNumber")
            }
        }

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            setPackage("com.whatsapp")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (tryStartActivity(sendIntent)) {
            return ToolExecutionResult(
                "send_whatsapp_message",
                true,
                "Opened WhatsApp with '$text' — select ${contactOrNumber.ifBlank { "contact" }} to send",
            )
        }

        val fallback = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://wa.me/?text=${URLEncoder.encode(text, "UTF-8")}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (tryStartActivity(fallback)) {
            ToolExecutionResult("send_whatsapp_message", true, "Opened WhatsApp Web with pre-filled message")
        } else {
            ToolExecutionResult("send_whatsapp_message", false, "WhatsApp is not installed")
        }
    }

    // 3. make_call_or_sms
    private fun makeCallOrSms(contactOrNumber: String, mode: String, message: String): ToolExecutionResult {
        val target = contactOrNumber.trim()
        val dialTarget = target.filter { it.isDigit() || it == '+' }
        return if (mode.lowercase(Locale.ROOT) == "sms") {
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$dialTarget")).apply {
                if (message.isNotBlank()) putExtra("sms_body", message)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (tryStartActivity(intent)) {
                ToolExecutionResult("make_call_or_sms", true, "Opened SMS composer for ${target.ifBlank { "new message" }}")
            } else {
                ToolExecutionResult("make_call_or_sms", false, "No SMS app available")
            }
        } else {
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$dialTarget")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (tryStartActivity(intent)) {
                ToolExecutionResult("make_call_or_sms", true, "Opened phone dialer for ${target.ifBlank { "call" }}")
            } else {
                ToolExecutionResult("make_call_or_sms", false, "No dialer app available")
            }
        }
    }

    // 4. set_alarm_or_timer
    private fun setAlarmOrTimer(args: JSONObject): ToolExecutionResult {
        val mode = args.optString("mode", "timer").lowercase(Locale.ROOT)
        val label = args.optString("label", "Momo").ifBlank { "Momo" }
        return if (mode == "alarm") {
            val hour = args.optInt("hour", 7).coerceIn(0, 23)
            val minute = args.optInt("minute", 0).coerceIn(0, 59)
            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour)
                putExtra(AlarmClock.EXTRA_MINUTES, minute)
                putExtra(AlarmClock.EXTRA_MESSAGE, label)
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (tryStartActivity(intent)) {
                ToolExecutionResult("set_alarm_or_timer", true, String.format(Locale.US, "Alarm set for %02d:%02d (%s)", hour, minute, label))
            } else {
                ToolExecutionResult("set_alarm_or_timer", false, "No Clock app available to set alarm")
            }
        } else {
            val secs = args.optInt("duration_seconds", 60).coerceAtLeast(1)
            val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, secs)
                putExtra(AlarmClock.EXTRA_MESSAGE, label)
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (tryStartActivity(intent)) {
                ToolExecutionResult("set_alarm_or_timer", true, "Started ${secs}s timer ($label)")
            } else {
                ToolExecutionResult("set_alarm_or_timer", false, "No Clock app available for timer")
            }
        }
    }

    // 5. control_device_settings
    private fun controlDeviceSettings(setting: String, value: String): ToolExecutionResult {
        val s = setting.lowercase(Locale.ROOT)
        val v = value.lowercase(Locale.ROOT)
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

        return when (s) {
            "media_volume", "ring_volume" -> {
                val stream = if (s == "ring_volume") AudioManager.STREAM_RING else AudioManager.STREAM_MUSIC
                val max = am.getStreamMaxVolume(stream).coerceAtLeast(1)
                val cur = am.getStreamVolume(stream)
                val next = when {
                    v == "mute" -> 0
                    v == "up" || v == "increase" -> (cur + (max / 6).coerceAtLeast(1)).coerceAtMost(max)
                    v == "down" || v == "decrease" -> (cur - (max / 6).coerceAtLeast(1)).coerceAtLeast(0)
                    v.toIntOrNull() != null -> ((v.toInt().coerceIn(0, 100) / 100f) * max).toInt()
                    else -> cur
                }
                try {
                    am.setStreamVolume(stream, next, AudioManager.FLAG_SHOW_UI)
                    val pct = ((next.toFloat() / max) * 100).toInt()
                    ToolExecutionResult("control_device_settings", true, "${s.replace('_', ' ')} set to $pct%")
                } catch (_: SecurityException) {
                    ToolExecutionResult(
                        "control_device_settings",
                        false,
                        "Grant Do Not Disturb access to adjust ringer volume",
                        permissionNeeded = "DND",
                    )
                }
            }
            "flashlight" -> {
                val turnOn = v != "off" && v != "false" && v != "0"
                val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                    ?: return ToolExecutionResult("control_device_settings", false, "Camera service unavailable")
                val torchCamId = cm.cameraIdList.firstOrNull { id ->
                    val chars = cm.getCameraCharacteristics(id)
                    chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                        chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                } ?: cm.cameraIdList.firstOrNull { id ->
                    cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                }
                if (torchCamId == null) {
                    return ToolExecutionResult("control_device_settings", false, "No flashlight hardware found")
                }
                try {
                    cm.setTorchMode(torchCamId, turnOn)
                    ToolExecutionResult("control_device_settings", true, "Flashlight turned ${if (turnOn) "ON" else "OFF"}")
                } catch (e: SecurityException) {
                    ToolExecutionResult(
                        "control_device_settings",
                        false,
                        "Camera permission needed for flashlight",
                        permissionNeeded = "CAMERA",
                    )
                } catch (e: Exception) {
                    ToolExecutionResult("control_device_settings", false, "Flashlight unavailable: ${e.message}")
                }
            }
            "brightness" -> {
                val pct = v.toIntOrNull()
                if (pct != null && Settings.System.canWrite(context)) {
                    val level = ((pct.coerceIn(5, 100) / 100f) * 255).toInt()
                    Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                    Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, level)
                    ToolExecutionResult("control_device_settings", true, "Brightness set to $pct%")
                } else if (pct != null) {
                    val i = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    tryStartActivity(i)
                    ToolExecutionResult(
                        "control_device_settings",
                        false,
                        "Allow 'Modify system settings' to control brightness directly",
                        permissionNeeded = "WRITE_SETTINGS",
                    )
                } else {
                    tryStartActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    ToolExecutionResult("control_device_settings", true, "Opened Display Settings")
                }
            }
            "wifi" -> {
                val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Intent(Settings.Panel.ACTION_WIFI)
                } else {
                    Intent(Settings.ACTION_WIFI_SETTINGS)
                }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                tryStartActivity(intent)
                ToolExecutionResult("control_device_settings", true, "Opened Wi-Fi controls")
            }
            "bluetooth" -> {
                tryStartActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                ToolExecutionResult("control_device_settings", true, "Opened Bluetooth settings")
            }
            "dnd" -> {
                val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                tryStartActivity(intent)
                ToolExecutionResult("control_device_settings", true, "Opened Do Not Disturb settings")
            }
            else -> ToolExecutionResult("control_device_settings", false, "Unsupported setting: $setting")
        }
    }

    // 6. control_media
    private fun controlMedia(command: String): ToolExecutionResult {
        val keyCode = when (command.lowercase(Locale.ROOT)) {
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous", "prev" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val now = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        am.dispatchMediaKeyEvent(KeyEvent(now, now + 20, KeyEvent.ACTION_UP, keyCode, 0))
        return ToolExecutionResult("control_media", true, "Sent media command: $command")
    }

    // 7. search_web_or_youtube
    private fun searchWebOrYoutube(query: String, platform: String): ToolExecutionResult {
        val q = query.trim()
        if (q.isBlank()) return ToolExecutionResult("search_web_or_youtube", false, "Empty search query")
        val encoded = URLEncoder.encode(q, "UTF-8")
        return if (platform.lowercase(Locale.ROOT) == "youtube") {
            val ytIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$encoded"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            tryStartActivity(ytIntent)
            ToolExecutionResult("search_web_or_youtube", true, "Searched YouTube for '$q'")
        } else {
            val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encoded"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            tryStartActivity(webIntent)
            ToolExecutionResult("search_web_or_youtube", true, "Searched Web for '$q'")
        }
    }

    // 8. manage_notes
    private suspend fun manageNotes(operation: String, title: String, content: String): ToolExecutionResult {
        return when (operation.lowercase(Locale.ROOT)) {
            "save" -> {
                val cleanBody = content.ifBlank { title }.ifBlank { "Quick note" }
                val cleanTitle = title.ifBlank { cleanBody.take(32) }
                val note = NoteEntity(
                    id = UUID.randomUUID().toString(),
                    title = cleanTitle,
                    content = cleanBody,
                    updatedAt = System.currentTimeMillis(),
                )
                dao.upsertNote(note)
                ToolExecutionResult("manage_notes", true, "Saved note '$cleanTitle'")
            }
            "delete" -> {
                val deleted = dao.deleteNoteByIdOrTitle(title, title.ifBlank { content })
                ToolExecutionResult("manage_notes", deleted > 0, if (deleted > 0) "Deleted note '$title'" else "No matching note found")
            }
            else -> {
                val notes = dao.getAllNotes()
                if (notes.isEmpty()) {
                    ToolExecutionResult("manage_notes", true, "You have no saved notes yet.")
                } else {
                    val summary = notes.take(5).joinToString(" | ") { "${it.title}: ${it.content.take(40)}" }
                    ToolExecutionResult("manage_notes", true, "Notes (${notes.size}): $summary")
                }
            }
        }
    }

    // 9. schedule_reminder
    private suspend fun scheduleReminder(text: String, delayOrTime: String): ToolExecutionResult {
        val cleanText = text.trim().ifBlank { "Check your reminder!" }
        val dueMs = ReminderScheduler.parseDueMillis(delayOrTime)
        val rem = ReminderEntity(
            id = UUID.randomUUID().toString(),
            text = cleanText,
            dueAtMillis = dueMs,
            dueLabel = delayOrTime,
            done = false,
            createdAt = System.currentTimeMillis(),
        )
        dao.upsertReminder(rem)
        ReminderScheduler.schedule(context, rem)
        return ToolExecutionResult("schedule_reminder", true, "Scheduled reminder '$cleanText' ($delayOrTime)")
    }

    // 10. run_routine
    private suspend fun runRoutine(routineName: String): ToolExecutionResult {
        val all = dao.getAllRoutines()
        val q = routineName.trim().lowercase(Locale.ROOT)
        val match = all.firstOrNull { it.enabled && (it.name.lowercase(Locale.ROOT) == q || it.name.lowercase(Locale.ROOT).contains(q)) }
            ?: all.firstOrNull { it.enabled }
            ?: return ToolExecutionResult("run_routine", false, "No enabled routines found")

        val steps = RoutineStep.listFromJson(match.stepsJson)
        val stepSummaries = mutableListOf<String>()
        for (step in steps) {
            if (step.delayMs > 0) delay(step.delayMs.coerceAtMost(2000L))
            val args = runCatching { JSONObject(step.argsJson) }.getOrDefault(JSONObject())
            val res = execute(step.tool, args)
            stepSummaries += res.summary
        }
        dao.markRoutineRun(match.id, System.currentTimeMillis())
        return ToolExecutionResult("run_routine", true, "Ran routine '${match.name}': ${stepSummaries.joinToString(" -> ")}")
    }

    // 11. control_cat
    private fun controlCat(behavior: String): ToolExecutionResult {
        val ok = catController.triggerBehavior(behavior)
        return ToolExecutionResult(
            "control_cat",
            ok,
            if (ok) "Cat triggered '$behavior'" else "Unknown cat behavior '$behavior'",
        )
    }

    // 12. screen_assist_action
    private fun screenAssist(action: String, targetText: String): ToolExecutionResult {
        val svc = MomoAccessibilityService.instance
        if (svc == null) {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            tryStartActivity(intent)
            return ToolExecutionResult(
                "screen_assist_action",
                false,
                "Enable Momo AI Accessibility Service in Settings for screen reading & click actions.",
                permissionNeeded = "ACCESSIBILITY",
            )
        }
        return when (action.lowercase(Locale.ROOT)) {
            "read_screen" -> {
                val txt = svc.readVisibleText()
                ToolExecutionResult("screen_assist_action", true, if (txt.isBlank()) "Screen appears empty." else "Visible text:\n$txt")
            }
            "click_text" -> {
                val clicked = svc.clickByText(targetText)
                ToolExecutionResult("screen_assist_action", clicked, if (clicked) "Clicked '$targetText'" else "Could not find clickable '$targetText'")
            }
            else -> {
                val done = svc.performSystemAction(action)
                ToolExecutionResult("screen_assist_action", done, if (done) "Performed $action" else "Could not perform $action")
            }
        }
    }

    private fun tryStartActivity(intent: Intent): Boolean {
        return try {
            context.startActivity(intent)
            true
        } catch (_: Throwable) {
            false
        }
    }
}
