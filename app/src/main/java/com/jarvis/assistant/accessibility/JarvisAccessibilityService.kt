package com.jarvis.assistant.accessibility

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Path
import android.graphics.Rect
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Settings
import android.telephony.SmsManager
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.jarvis.assistant.data.PlayStoreCatalog
import java.util.Locale

/**
 * JarvisAccessibilityService provides SAFE, user-requested UI automation:
 * - Read visible text on screen
 * - Click a node by visible text/label
 * - Click by screen coordinates (only when explicitly requested)
 * - Scroll up/down
 * - Press Back / Home
 * - Launch an app by package name (e.g. Free Fire)
 *
 * IMPORTANT SAFETY NOTE:
 * This service is for accessibility and personal hands-free assistance only.
 * It is NOT intended for real-time competitive gaming automation, macros,
 * recoil scripts, or anti-cheat bypass. Games like Free Fire may restrict or
 * ban automated input; use only for non-competitive, user-requested actions
 * such as launching the app.
 */
class JarvisAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var watchActive = false
    private var installAttemptsLeft = 0
    private var torchOn = false
    private val audioManager: AudioManager? by lazy {
        getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    private val cameraManager: CameraManager? by lazy {
        getSystemService(Context.CAMERA_SERVICE) as? CameraManager
    }

    private val screenWatchRunnable = object : Runnable {
        override fun run() {
            if (!watchActive) return
            try {
                if (screenWatchEnabled) captureLiveScreen()
            } catch (_: Exception) {}
            mainHandler.postDelayed(this, SCREEN_POLL_MS)
        }
    }

    private val installTapRunnable = object : Runnable {
        override fun run() {
            if (installAttemptsLeft <= 0) return
            installAttemptsLeft--
            val clicked = clickPlayStoreInstallButton()
            if (!clicked && installAttemptsLeft > 0) {
                mainHandler.postDelayed(this, 1200L)
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        watchActive = true
        mainHandler.removeCallbacks(screenWatchRunnable)
        mainHandler.postDelayed(screenWatchRunnable, 600L)
        Log.i(TAG, "Jarvis AccessibilityService connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Live screen observation happens in a light periodic loop (screenWatchRunnable).
    }

    override fun onInterrupt() {
        Log.w(TAG, "Jarvis AccessibilityService interrupted")
    }

    override fun onDestroy() {
        watchActive = false
        mainHandler.removeCallbacks(screenWatchRunnable)
        mainHandler.removeCallbacks(installTapRunnable)
        if (instance === this) instance = null
        super.onDestroy()
    }

    // -----------------------------------------------------------------------
    // Live automatic screen observation
    // -----------------------------------------------------------------------

    private fun captureLiveScreen() {
        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString().orEmpty()
        // When Jarvis itself is on screen keep the last real (non-Jarvis) screen context.
        if (pkg == applicationContext.packageName) return
        val texts = mutableListOf<String>()
        collectText(root, texts, 0)
        val combined = texts
            .map { it.trim() }
            .filter { it.isNotBlank() && it.length <= 180 }
            .distinct()
            .take(70)
            .joinToString(" | ")
        if (combined.isNotBlank()) {
            liveScreenText = combined.take(1400)
            liveScreenPackage = pkg
            liveScreenUpdatedAt = System.currentTimeMillis()
        }
    }

    // -----------------------------------------------------------------------
    // Play Store install helper
    // -----------------------------------------------------------------------

    private fun installApp(target: String?): ActionResult {
        val query = target?.trim().orEmpty()
        if (query.isBlank() || query.lowercase(Locale.ROOT) in STORE_NAMES) return openPlayStoreHome()
        val pm = applicationContext.packageManager
        val resolvedPkg = PlayStoreCatalog.packageFor(query)
            ?: findInstalledPackageByLabel(pm, query)
        val storeUri = if (resolvedPkg != null) {
            "market://details?id=$resolvedPkg"
        } else {
            "market://search?q=${Uri.encode(query)}&c=apps"
        }
        return try {
            val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse(storeUri)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                setPackage("com.android.vending")
            }
            try {
                startActivity(marketIntent)
            } catch (_: Exception) {
                val https = if (resolvedPkg != null) {
                    "https://play.google.com/store/apps/details?id=$resolvedPkg"
                } else {
                    "https://play.google.com/store/search?q=${Uri.encode(query)}&c=apps"
                }
                startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(https)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }
            scheduleInstallTap()
            ActionResult(true, "Opened Play Store for \"$query\" and tapping Install.")
        } catch (e: Exception) {
            ActionResult(false, "Could not open Play Store: ${e.message}")
        }
    }

    private fun openPlayStoreHome(): ActionResult {
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=apps")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                setPackage("com.android.vending")
            }
            startActivity(intent)
            ActionResult(true, "Opened Play Store.")
        } catch (e: Exception) {
            try {
                startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps")).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
                ActionResult(true, "Opened Play Store website.")
            } catch (e2: Exception) {
                ActionResult(false, "Could not open Play Store: ${e2.message}")
            }
        }
    }

    private fun scheduleInstallTap() {
        mainHandler.removeCallbacks(installTapRunnable)
        installAttemptsLeft = 16
        mainHandler.postDelayed(installTapRunnable, 1500L)
    }

    private fun clickPlayStoreInstallButton(): Boolean {
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString() != PLAY_STORE_PKG) return false
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        collectAll(root, nodes)
        var target: AccessibilityNodeInfo? = null
        val labels = listOf("install", "update")
        outer@ for (node in nodes) {
            val text = node.text?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
            val desc = node.contentDescription?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
            for (label in labels) {
                if (text == label || desc == label || text == "$label now" || desc == "$label now") {
                    target = node
                    break@outer
                }
            }
        }
        if (target == null) {
            target = nodes.firstOrNull { node ->
                val text = node.text?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
                val desc = node.contentDescription?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
                text == "open" || desc == "open"
            }
        }
        val nodeToClick = target
        val clicked = if (nodeToClick != null) clickNodeForInstall(nodeToClick) else false
        recycleNodes(nodes)
        return clicked
    }

    private fun clickNodeForInstall(node: AccessibilityNodeInfo): Boolean {
        try {
            if (node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            var parent = node.parent
            var depth = 0
            while (parent != null && depth < 6) {
                if (parent.isClickable && parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
                val next = parent.parent
                depth++
                parent = next
            }
            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (!rect.isEmpty) {
                return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
        } catch (_: Exception) {}
        return false
    }

    private fun findInstalledPackageByLabel(pm: PackageManager, query: String): String? {
        val q = query.lowercase().trim()
        if (q.isBlank()) return null
        val apps = try {
            pm.getInstalledApplications(PackageManager.GET_META_DATA)
        } catch (_: Exception) {
            return null
        }
        var bestPkg: String? = null
        var bestScore = 0
        for (info in apps) {
            val label = try {
                pm.getApplicationLabel(info).toString().lowercase()
            } catch (_: Exception) {
                info.packageName.lowercase()
            }
            val score = when {
                label == q -> 100
                label.startsWith(q) -> 80
                label.contains(q) -> 60
                q.contains(label) && label.length >= 4 -> 50
                info.packageName.lowercase().contains(q) -> 40
                else -> 0
            }
            if (score > bestScore) {
                bestScore = score
                bestPkg = info.packageName
            }
        }
        return bestPkg
    }

    fun performAction(name: String, target: String?): ActionResult {
        return when (name.lowercase(Locale.ROOT)) {
            "open_app" -> openApp(target)
            "install_app", "play_store_install", "install_from_play_store" -> installApp(target)
            "open_play_store" -> if (target.isNullOrBlank()) openPlayStoreHome() else installApp(target)
            "uninstall_app" -> uninstallApp(target)
            "app_info" -> openAppInfo(target)
            "click_text", "tap" -> clickByText(target)
            "long_press", "long_click" -> longPressByText(target)
            "scroll", "swipe" -> if (name.equals("swipe", true)) swipe(target) else scroll(target)
            "scroll_down" -> scroll("down")
            "scroll_up" -> scroll("up")
            "type_text" -> typeText(target)
            "back" -> doGlobal(GLOBAL_ACTION_BACK, "Back")
            "home" -> doGlobal(GLOBAL_ACTION_HOME, "Home")
            "recents", "recent_apps" -> doGlobal(GLOBAL_ACTION_RECENTS, "Recent apps")
            "notifications", "notification_shade" -> doGlobal(GLOBAL_ACTION_NOTIFICATIONS, "Notification shade")
            "quick_settings" -> doGlobal(GLOBAL_ACTION_QUICK_SETTINGS, "Quick settings")
            "lock_screen" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                doGlobal(GLOBAL_ACTION_LOCK_SCREEN, "Lock screen")
            } else ActionResult(false, "Lock screen requires Android 9+.")
            "screenshot" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                doGlobal(GLOBAL_ACTION_TAKE_SCREENSHOT, "Screenshot")
            } else ActionResult(false, "Screenshot action requires Android 11+.")
            "power_menu" -> doGlobal(GLOBAL_ACTION_POWER_DIALOG, "Power menu")
            "volume" -> controlVolume(target)
            "media_control", "media" -> controlMedia(target)
            "flashlight", "torch" -> controlFlashlight(target)
            "brightness" -> controlBrightness(target)
            "open_settings" -> openSystemSettings(target)
            "open_panel" -> openPanel(target)
            "dial", "call" -> dialNumber(target)
            "compose_sms", "send_sms" -> composeSms(target)
            "whatsapp", "send_whatsapp" -> openWhatsApp(target)
            "email", "send_email" -> composeEmail(target)
            "navigate", "maps", "navigation" -> navigateTo(target)
            "set_alarm", "alarm" -> setAlarm(target)
            "set_timer", "timer" -> setTimer(target)
            "share_text", "share" -> shareText(target)
            "read_screen" -> readScreen()
            "speak_only" -> ActionResult(true, "No device action needed.")
            else -> ActionResult(false, "Unknown action: $name")
        }
    }

    private fun openApp(packageName: String?): ActionResult {
        val query = packageName?.trim().orEmpty()
        if (query.isBlank()) return ActionResult(false, "No app name or package provided.")
        return try {
            val pm = applicationContext.packageManager
            val launchIntent = pm.getLaunchIntentForPackage(query)
                ?: findLaunchIntentByLabel(pm, query)
                ?: return ActionResult(false, "App not found: $query. Make sure it is installed.")
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(launchIntent)
            ActionResult(true, "Launched $query")
        } catch (e: Exception) {
            ActionResult(false, "Failed to launch $query: ${e.message}")
        }
    }

    /**
     * Lets the model pass an app's visible name ("Free Fire", "Instagram") instead of a
     * package name: finds the best matching installed app and returns its launch intent.
     */
    private fun findLaunchIntentByLabel(pm: PackageManager, query: String): Intent? {
        val apps = try {
            pm.getInstalledApplications(PackageManager.GET_META_DATA)
        } catch (_: Exception) {
            emptyList()
        }
        val q = query.lowercase().trim()
        val selfPkg = applicationContext.packageName
        var bestScore = 0
        var bestPkg: String? = null
        for (info in apps) {
            if (info.packageName == selfPkg) continue
            val label = try {
                pm.getApplicationLabel(info).toString()
            } catch (_: Exception) {
                info.packageName
            }
            val l = label.lowercase()
            val pkg = info.packageName.lowercase()
            val score = when {
                l == q -> 100
                l.startsWith(q) -> 85
                l.contains(q) -> 70
                q.contains(l) && l.length >= 3 -> 60
                pkg == q -> 95
                pkg.endsWith(".$q") || pkg.contains(q) -> 45
                else -> 0
            }
            if (score > bestScore) {
                bestScore = score
                bestPkg = info.packageName
            }
        }
        return bestPkg?.let { pm.getLaunchIntentForPackage(it) }
    }

    private fun typeText(target: String?): ActionResult {
        val text = target?.trim().orEmpty()
        if (text.isBlank()) return ActionResult(false, "No text provided to type.")
        val root = rootInActiveWindow ?: return ActionResult(false, "No active window to type in. Is Accessibility enabled?")
        var node: AccessibilityNodeInfo? = try {
            root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        } catch (_: Exception) {
            null
        }
        if (node == null || !node.isEditable) {
            val editables = mutableListOf<AccessibilityNodeInfo>()
            collectEditable(root, editables)
            node = editables.firstOrNull()
        }
        if (node == null) return ActionResult(false, "No text field found on screen.")
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        return if (ok) ActionResult(true, "Typed \"$text\"")
        else ActionResult(false, "Could not type into the text field.")
    }

    private fun collectEditable(node: AccessibilityNodeInfo, out: MutableList<AccessibilityNodeInfo>) {
        if (node.isEditable) out.add(AccessibilityNodeInfo.obtain(node))
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectEditable(child, out)
            child.recycle()
        }
    }

    private fun openSystemSettings(target: String?): ActionResult {
        val raw = target?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val action = when {
            raw.contains("wifi") || raw.contains("wi-fi") || raw.contains("internet") -> Settings.ACTION_WIFI_SETTINGS
            raw.contains("bluetooth") -> Settings.ACTION_BLUETOOTH_SETTINGS
            raw.contains("data") || raw.contains("mobile network") || raw.contains("sim") -> Settings.ACTION_DATA_ROAMING_SETTINGS
            raw.contains("airplane") || raw.contains("flight") -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
            raw.contains("hotspot") || raw.contains("tether") || raw.contains("wireless") -> Settings.ACTION_WIRELESS_SETTINGS
            raw.contains("location") || raw.contains("gps") -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            raw.contains("battery") -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            raw.contains("sound") || raw.contains("ringtone") || raw.contains("volume") -> Settings.ACTION_SOUND_SETTINGS
            raw.contains("display") || raw.contains("brightness") || raw.contains("screen") -> Settings.ACTION_DISPLAY_SETTINGS
            raw.contains("accessibility") -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            raw.contains("notification") -> Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS
            raw.contains("security") -> Settings.ACTION_SECURITY_SETTINGS
            raw.contains("privacy") ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Settings.ACTION_PRIVACY_SETTINGS
                else Settings.ACTION_SECURITY_SETTINGS
            raw.contains("location") -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            raw.contains("app") -> Settings.ACTION_APPLICATION_SETTINGS
            raw.contains("nfc") -> Settings.ACTION_NFC_SETTINGS
            raw.contains("vpn") -> Settings.ACTION_VPN_SETTINGS
            raw.contains("cast") || raw.contains("screen cast") -> Settings.ACTION_CAST_SETTINGS
            raw.contains("storage") -> Settings.ACTION_INTERNAL_STORAGE_SETTINGS
            raw.contains("language") || raw.contains("locale") -> Settings.ACTION_LOCALE_SETTINGS
            raw.contains("keyboard") || raw.contains("input") -> Settings.ACTION_INPUT_METHOD_SETTINGS
            raw.contains("date") || raw.contains("time") -> Settings.ACTION_DATE_SETTINGS
            raw.contains("developer") -> Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS
            raw.contains("about") || raw.contains("device info") -> Settings.ACTION_DEVICE_INFO_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        return openIntent(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), "Settings")
    }

    private fun openPanel(target: String?): ActionResult {
        val raw = target?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val intent = when {
            raw.contains("wifi") || raw.contains("wi-fi") || raw.contains("internet") -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
                else Intent(Settings.ACTION_WIFI_SETTINGS)
            }
            raw.contains("volume") || raw.contains("sound") -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Intent(Settings.Panel.ACTION_VOLUME)
                else Intent(Settings.ACTION_SOUND_SETTINGS)
            }
            raw.contains("nfc") -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Intent(Settings.Panel.ACTION_NFC)
                else Intent(Settings.ACTION_NFC_SETTINGS)
            }
            raw.contains("bluetooth") -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            raw.contains("data") -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
                else Intent(Settings.ACTION_DATA_ROAMING_SETTINGS)
            }
            else -> return openSystemSettings(target)
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return openIntent(intent, "Panel")
    }

    private fun openIntent(intent: Intent, label: String): ActionResult {
        return try {
            startActivity(intent)
            ActionResult(true, "Opened $label")
        } catch (e: Exception) {
            ActionResult(false, "Could not open $label: ${e.message}")
        }
    }

    private fun startView(uri: String, fallbackPackage: String? = null): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (!fallbackPackage.isNullOrBlank()) setPackage(fallbackPackage)
            }
            try {
                startActivity(intent)
                true
            } catch (_: Exception) {
                if (!fallbackPackage.isNullOrBlank()) {
                    val generic = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    startActivity(generic)
                    true
                } else false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun controlVolume(target: String?): ActionResult {
        val am = audioManager ?: return ActionResult(false, "Audio service unavailable.")
        val raw = target?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val stream = when {
            raw.contains("ring") || raw.contains("call") -> AudioManager.STREAM_RING
            raw.contains("alarm") -> AudioManager.STREAM_ALARM
            raw.contains("notification") -> AudioManager.STREAM_NOTIFICATION
            else -> AudioManager.STREAM_MUSIC
        }
        val max = am.getStreamMaxVolume(stream).coerceAtLeast(1)
        val current = am.getStreamVolume(stream)
        val step = (max / 8).coerceAtLeast(1)
        val pct = Regex("(\\d{1,3})").find(raw)?.groupValues?.get(1)?.toIntOrNull()
        val next = when {
            raw.contains("mute") || raw.contains("silent") -> 0
            raw.contains("unmute") -> (max / 2).coerceAtLeast(1)
            raw.contains("up") || raw.contains("increase") || raw.contains("barha") ||
                raw.contains("barhao") || raw.contains("zyada") || raw.contains("tez") ||
                raw.contains("high") -> (current + step).coerceAtMost(max)
            raw.contains("down") || raw.contains("decrease") || raw.contains("kam") ||
                raw.contains("dheema") || raw.contains("low") -> (current - step).coerceAtLeast(0)
            pct != null -> (max * pct.coerceIn(0, 100) / 100).coerceIn(0, max)
            else -> current
        }
        return try {
            am.setStreamVolume(stream, next, AudioManager.FLAG_SHOW_UI)
            val percent = next * 100 / max
            ActionResult(true, "Volume $percent%")
        } catch (e: Exception) {
            ActionResult(false, "Could not change volume: ${e.message}")
        }
    }

    private fun controlMedia(target: String?): ActionResult {
        val am = audioManager ?: return ActionResult(false, "Audio service unavailable.")
        val raw = target?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val keyCode = when {
            raw.contains("next") || raw.contains("agla") || raw.contains("skip") -> KeyEvent.KEYCODE_MEDIA_NEXT
            raw.contains("previous") || raw.contains("prev") || raw.contains("pichla") -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            raw.contains("pause") || raw.contains("stop") -> KeyEvent.KEYCODE_MEDIA_PAUSE
            raw.contains("play") || raw.contains("chalao") || raw.contains("bajao") -> KeyEvent.KEYCODE_MEDIA_PLAY
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        return try {
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            ActionResult(true, "Media control: $raw")
        } catch (e: Exception) {
            ActionResult(false, "Could not control media: ${e.message}")
        }
    }

    private fun controlFlashlight(target: String?): ActionResult {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            return ActionResult(false, "Camera permission needed for flashlight. Connected Integrations me 'Allow Camera' dabayein.")
        }
        val cm = cameraManager ?: return ActionResult(false, "Flashlight not available on this device.")
        val raw = target?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val want = when {
            raw.contains("off") || raw.contains("band") -> false
            raw.contains("on") || raw.contains("chalu") || raw.contains("jalo") -> true
            else -> !torchOn
        }
        return try {
            val id = cm.cameraIdList.firstOrNull { cameraId ->
                try {
                    cm.getCameraCharacteristics(cameraId)
                        .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                } catch (_: Exception) {
                    false
                }
            } ?: return ActionResult(false, "This device has no flashlight.")
            cm.setTorchMode(id, want)
            torchOn = want
            ActionResult(true, if (want) "Flashlight on" else "Flashlight off")
        } catch (e: Exception) {
            ActionResult(false, "Could not toggle flashlight: ${e.message}")
        }
    }

    private fun controlBrightness(target: String?): ActionResult {
        if (!Settings.System.canWrite(applicationContext)) {
            return ActionResult(
                false,
                "Brightness permission is not allowed. Connected Integrations me 'Allow Brightness Control' dabayein."
            )
        }
        val raw = target?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val resolver = contentResolver
        val current = try {
            Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        } catch (_: Exception) {
            128
        }
        val pct = Regex("(\\d{1,3})").find(raw)?.groupValues?.get(1)?.toIntOrNull()
        return try {
            if (raw.contains("auto")) {
                Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC)
                return ActionResult(true, "Brightness set to automatic")
            }
            if (raw.contains("auto") || raw.contains("automatic")) {
                Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC)
                return ActionResult(true, "Brightness set to automatic")
            }
            val next = when {
                raw.contains("up") || raw.contains("increase") || raw.contains("barha") ||
                    raw.contains("barhao") || raw.contains("zyada") -> current + 45
                raw.contains("down") || raw.contains("decrease") || raw.contains("kam") ||
                    raw.contains("dheema") || raw.contains("low") -> current - 45
                pct != null -> pct.coerceIn(0, 100) * 255 / 100
                else -> current
            }.coerceIn(12, 255)
            Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, next)
            ActionResult(true, "Brightness ${next * 100 / 255}%")
        } catch (e: Exception) {
            ActionResult(false, "Could not change brightness: ${e.message}")
        }
    }

    private fun findNumberOrContact(raw: String): String? {
        val direct = raw.filter { it.isDigit() || it == '+' }
        if (direct.length >= 3) return direct
        val name = raw.trim()
        if (name.isBlank()) return null
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return null
        }
        return try {
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            )
            contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                null
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                var best: String? = null
                var bestScore = 0
                while (cursor.moveToNext()) {
                    val display = cursor.getString(nameIdx)?.trim().orEmpty()
                    val number = cursor.getString(numIdx)?.trim().orEmpty()
                    if (display.isBlank() || number.isBlank()) continue
                    val l = display.lowercase(Locale.ROOT)
                    val q = name.lowercase(Locale.ROOT)
                    val score = when {
                        l == q -> 100
                        l.startsWith(q) -> 80
                        l.contains(q) -> 60
                        q.contains(l) && l.length >= 3 -> 50
                        else -> 0
                    }
                    if (score > bestScore) {
                        bestScore = score
                        best = number
                    }
                }
                best
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun dialNumber(target: String?): ActionResult {
        val raw = target?.trim().orEmpty()
        val number = if (raw.isBlank()) null else findNumberOrContact(raw)
        if (number.isNullOrBlank()) {
            return try {
                startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
                ActionResult(true, "Dialer opened")
            } catch (e: Exception) {
                ActionResult(false, "Could not open dialer: ${e.message}")
            }
        }
        val uri = Uri.parse("tel:${Uri.encode(number)}")
        val canCallDirectly = checkSelfPermission(Manifest.permission.CALL_PHONE) ==
            PackageManager.PERMISSION_GRANTED
        return try {
            if (canCallDirectly) {
                startActivity(Intent(Intent.ACTION_CALL, uri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
                ActionResult(true, "Calling $number")
            } else {
                startActivity(Intent(Intent.ACTION_DIAL, uri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
                ActionResult(true, "Dialer opened for $number (Allow Call permission for direct call)")
            }
        } catch (e: Exception) {
            ActionResult(false, "Could not start call: ${e.message}")
        }
    }

    private fun composeSms(target: String?): ActionResult {
        val raw = target?.trim().orEmpty()
        val parts = raw.split("|", limit = 2)
        val rawNumber = parts.getOrNull(0)?.trim().orEmpty()
        val body = parts.getOrNull(1)?.trim().orEmpty()
        val number = if (rawNumber.isBlank()) null else findNumberOrContact(rawNumber)
        val canSendDirectly = checkSelfPermission(Manifest.permission.SEND_SMS) ==
            PackageManager.PERMISSION_GRANTED
        if (canSendDirectly && !number.isNullOrBlank() && body.isNotBlank()) {
            return try {
                val sms = SmsManager.getDefault()
                val cleanNumber = number.filter { it.isDigit() || it == '+' }
                if (body.length > 160) {
                    val partsList = sms.divideMessage(body)
                    sms.sendMultipartTextMessage(cleanNumber, null, partsList, null, null)
                } else {
                    sms.sendTextMessage(cleanNumber, null, body, null, null)
                }
                ActionResult(true, "SMS sent to $number")
            } catch (e: Exception) {
                ActionResult(false, "Could not send SMS: ${e.message}")
            }
        }
        val uri = Uri.parse("smsto:${Uri.encode(number.orEmpty())}")
        val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (body.isNotBlank()) putExtra("sms_body", body)
        }
        return openIntent(intent, "Messaging")
    }

    private fun openWhatsApp(target: String?): ActionResult {
        val raw = target?.trim().orEmpty()
        if (raw.isBlank()) {
            return if (startView("https://wa.me/", "com.whatsapp")) ActionResult(true, "Opened WhatsApp")
            else ActionResult(false, "WhatsApp is not installed.")
        }
        val parts = raw.split(Regex("\\s+"), limit = 2)
        val first = parts.getOrNull(0).orEmpty()
        val rest = parts.getOrNull(1).orEmpty()
        val number = if (first.any { it.isDigit() } || first.startsWith("+")) {
            first.filter { it.isDigit() }
        } else {
            findNumberOrContact(first)?.filter { it.isDigit() }.orEmpty()
        }
        val message = if (number.isNotBlank()) rest else raw
        val digits = number.filter { it.isDigit() }
        val url = if (digits.isNotBlank()) {
            "https://wa.me/$digits?text=${Uri.encode(message)}"
        } else {
            "https://wa.me/?text=${Uri.encode(message)}"
        }
        return if (startView(url, "com.whatsapp")) ActionResult(true, "Opened WhatsApp")
        else ActionResult(false, "WhatsApp is not installed.")
    }

    private fun composeEmail(target: String?): ActionResult {
        val raw = target?.trim().orEmpty()
        val parts = raw.split("|", limit = 3)
        val address = parts.getOrNull(0)?.trim().orEmpty()
        val subject = parts.getOrNull(1)?.trim().orEmpty()
        val body = parts.getOrNull(2)?.trim().orEmpty()
        val uri = Uri.parse("mailto:${Uri.encode(address)}")
        val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (subject.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, subject)
            if (body.isNotBlank()) putExtra(Intent.EXTRA_TEXT, body)
        }
        return openIntent(intent, "Email")
    }

    private fun navigateTo(target: String?): ActionResult {
        val place = target?.trim().orEmpty()
        if (place.isBlank()) return ActionResult(false, "No destination provided.")
        val uri = "geo:0,0?q=${Uri.encode(place)}"
        return if (startView(uri, "com.google.android.apps.maps")) {
            ActionResult(true, "Navigating to $place")
        } else {
            ActionResult(false, "Could not open Maps for \"$place\".")
        }
    }

    private fun setAlarm(target: String?): ActionResult {
        val raw = target?.trim().orEmpty()
        if (raw.isBlank()) return ActionResult(false, "No alarm time provided.")
        val timePart = raw.substringBefore("|").trim()
        val label = raw.substringAfter("|", "").trim()
        val match = Regex("(?i)(\\d{1,2})(?:[:.](\\d{2}))?\\s*(am|pm|baje|bajay)?").find(timePart)
            ?: return ActionResult(false, "Could not understand alarm time \"$raw\".")
        var hour = match.groupValues[1].toIntOrNull() ?: return ActionResult(false, "Invalid alarm hour.")
        val minute = match.groupValues[2].toIntOrNull() ?: 0
        val suffix = match.groupValues[3].lowercase(Locale.ROOT)
        if (suffix == "pm" && hour < 12) hour += 12
        if (suffix == "am" && hour == 12) hour = 0
        if (hour !in 0..23 || minute !in 0..59) {
            return ActionResult(false, "Invalid alarm time \"$raw\".")
        }
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Jarvis Alarm" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        return openIntent(intent, "Alarm")
    }

    private fun setTimer(target: String?): ActionResult {
        val raw = target?.trim().orEmpty()
        if (raw.isBlank()) return ActionResult(false, "No timer duration provided.")
        val durationPart = raw.substringBefore("|").trim()
        val label = raw.substringAfter("|", "").trim()
        var seconds = 0
        Regex("(?i)(\\d+)\\s*(hour|hr|ghanta|ghante)").find(durationPart)?.let {
            seconds += (it.groupValues[1].toIntOrNull() ?: 0) * 3600
        }
        Regex("(?i)(\\d+)\\s*(minute|min|mint)").find(durationPart)?.let {
            seconds += (it.groupValues[1].toIntOrNull() ?: 0) * 60
        }
        Regex("(?i)(\\d+)\\s*(second|sec|seconds)").find(durationPart)?.let {
            seconds += it.groupValues[1].toIntOrNull() ?: 0
        }
        if (seconds <= 0) {
            val plain = durationPart.toIntOrNull()
            if (plain != null) seconds = plain * 60
        }
        if (seconds <= 0) return ActionResult(false, "Could not understand timer duration \"$raw\".")
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Jarvis Timer" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        return openIntent(intent, "Timer")
    }

    private fun shareText(target: String?): ActionResult {
        val text = target?.trim().orEmpty()
        if (text.isBlank()) return ActionResult(false, "No text provided to share.")
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(send, "Share with").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
        return ActionResult(true, "Share menu opened")
    }

    private fun resolvePackageForTarget(target: String?): String? {
        val raw = target?.trim().orEmpty()
        if (raw.isBlank()) return null
        val pm = applicationContext.packageManager
        if (pm.getLaunchIntentForPackage(raw) != null) return raw
        PlayStoreCatalog.packageFor(raw)?.let { pkg ->
            if (pm.getLaunchIntentForPackage(pkg) != null) return pkg
        }
        return findInstalledPackageByLabel(pm, raw)
    }

    private fun openAppInfo(target: String?): ActionResult {
        val pkg = resolvePackageForTarget(target)
            ?: return ActionResult(false, "App not found: ${target.orEmpty()}")
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:$pkg")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return openIntent(intent, "App info")
    }

    private fun uninstallApp(target: String?): ActionResult {
        val pkg = resolvePackageForTarget(target)
            ?: return ActionResult(false, "App not found: ${target.orEmpty()}")
        if (pkg == applicationContext.packageName) {
            return ActionResult(false, "Jarvis apni khud ki app uninstall nahi kar sakti.")
        }
        val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return openIntent(intent, "Uninstall screen")
    }

    private fun clickByText(target: String?): ActionResult {
        val text = target?.trim().orEmpty()
        if (text.isBlank()) return ActionResult(false, "No text target provided to click.")

        // If target is coordinates "x,y", perform a gesture click.
        val coord = parseCoordinates(text)
        if (coord != null) {
            return clickAt(coord.first, coord.second)
        }

        val root = rootInActiveWindow ?: return ActionResult(false, "No active window to click in. Is Accessibility enabled?")
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        findNodesByText(root, text, nodes)

        // Prefer clickable nodes; otherwise try clickable parents.
        val clickable = nodes.firstOrNull { it.isClickable } ?: nodes.firstOrNull()
        if (clickable != null) {
            val ok = performClickNode(clickable)
            recycleNodes(nodes)
            return if (ok) ActionResult(true, "Clicked \"$text\"")
            else ActionResult(false, "Found \"$text\" but could not click it.")
        }

        // Fallback: case-insensitive tree scan
        val all = mutableListOf<AccessibilityNodeInfo>()
        collectAll(root, all)
        val match = all.firstOrNull { node ->
            val t = node.text?.toString().orEmpty()
            val d = node.contentDescription?.toString().orEmpty()
            t.equals(text, ignoreCase = true) || d.equals(text, ignoreCase = true) ||
                    t.contains(text, ignoreCase = true) || d.contains(text, ignoreCase = true)
        }
        val ok = if (match != null) performClickNode(match) else false
        recycleNodes(all)
        return if (ok) ActionResult(true, "Clicked \"$text\"")
        else ActionResult(false, "Could not find visible text \"$text\" on screen.")
    }

    private fun longPressByText(target: String?): ActionResult {
        val text = target?.trim().orEmpty()
        if (text.isBlank()) return ActionResult(false, "No text target provided to long-press.")
        val coord = parseCoordinates(text)
        if (coord != null) return longPressAt(coord.first, coord.second)
        val root = rootInActiveWindow
            ?: return ActionResult(false, "No active window. Is Accessibility enabled?")
        val all = mutableListOf<AccessibilityNodeInfo>()
        collectAll(root, all)
        val match = all.firstOrNull { node ->
            val t = node.text?.toString().orEmpty()
            val d = node.contentDescription?.toString().orEmpty()
            t.equals(text, ignoreCase = true) || d.equals(text, ignoreCase = true) ||
                t.contains(text, ignoreCase = true) || d.contains(text, ignoreCase = true)
        }
        var ok = false
        if (match != null) {
            if (match.isLongClickable && match.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)) {
                ok = true
            } else {
                var parent = match.parent
                var depth = 0
                while (parent != null && depth < 5 && !ok) {
                    if (parent.isLongClickable &&
                        parent.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)
                    ) ok = true
                    val next = parent.parent
                    depth++
                    parent = next
                }
                if (!ok) {
                    val rect = Rect()
                    match.getBoundsInScreen(rect)
                    if (!rect.isEmpty) {
                        ok = longPressAt(rect.centerX().toFloat(), rect.centerY().toFloat()).success
                    }
                }
            }
        }
        recycleNodes(all)
        return if (ok) ActionResult(true, "Long-pressed \"$text\"")
        else ActionResult(false, "Could not find \"$text\" to long-press.")
    }

    private fun longPressAt(x: Float, y: Float): ActionResult {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 650))
            .build()
        return dispatchSimpleGesture(gesture, "Long-pressed at ${x.toInt()},${y.toInt()}")
    }

    private fun swipe(target: String?): ActionResult {
        val raw = target?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val dm = resources.displayMetrics
        val w = dm.widthPixels.toFloat()
        val h = dm.heightPixels.toFloat()
        val coords = raw.split(",").map { it.trim().toFloatOrNull() }
        val (x1, y1, x2, y2) = if (coords.size == 4 && coords.all { it != null }) {
            listOf(coords[0]!!, coords[1]!!, coords[2]!!, coords[3]!!)
        } else {
            when {
                raw.contains("left") -> listOf(w * 0.8f, h * 0.5f, w * 0.2f, h * 0.5f)
                raw.contains("right") -> listOf(w * 0.2f, h * 0.5f, w * 0.8f, h * 0.5f)
                raw.contains("up") || raw.contains("oopar") -> listOf(w * 0.5f, h * 0.72f, w * 0.5f, h * 0.28f)
                else -> listOf(w * 0.5f, h * 0.28f, w * 0.5f, h * 0.72f)
            }
        }
        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 260))
            .build()
        return dispatchSimpleGesture(gesture, "Swiped")
    }

    private fun dispatchSimpleGesture(gesture: GestureDescription, okMessage: String): ActionResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            return ActionResult(false, "Gestures require Android 7.0+.")
        }
        val latch = java.util.concurrent.CountDownLatch(1)
        var success = false
        val dispatched = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                success = true
                latch.countDown()
            }
            override fun onCancelled(gestureDescription: GestureDescription?) {
                success = false
                latch.countDown()
            }
        }, null)
        if (!dispatched) return ActionResult(false, "Could not dispatch gesture.")
        try { latch.await(900, java.util.concurrent.TimeUnit.MILLISECONDS) } catch (_: InterruptedException) {}
        return if (success) ActionResult(true, okMessage) else ActionResult(false, "Gesture was cancelled.")
    }

    private fun performClickNode(node: AccessibilityNodeInfo): Boolean {
        if (node.isClickable) {
            return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        // Try parent
        var parent = node.parent
        var depth = 0
        while (parent != null && depth < 5) {
            if (parent.isClickable) {
                val result = parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                parent.recycle()
                return result
            }
            val next = parent.parent
            parent.recycle()
            parent = next
            depth++
        }
        // Fallback: click center bounds via gesture
        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (!rect.isEmpty) {
            return clickAt(rect.centerX().toFloat(), rect.centerY().toFloat()).success
        }
        return false
    }

    private fun clickAt(x: Float, y: Float): ActionResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            return ActionResult(false, "Gesture clicks require Android 7.0+.")
        }
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 100))
            .build()
        var dispatched = false
        val latch = java.util.concurrent.CountDownLatch(1)
        var success = false
        dispatched = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                success = true
                latch.countDown()
            }
            override fun onCancelled(gestureDescription: GestureDescription?) {
                success = false
                latch.countDown()
            }
        }, null)
        if (!dispatched) return ActionResult(false, "Could not dispatch click gesture.")
        try { latch.await(2, java.util.concurrent.TimeUnit.SECONDS) } catch (_: InterruptedException) {}
        return if (success) ActionResult(true, "Clicked at ${x.toInt()},${y.toInt()}")
        else ActionResult(false, "Click gesture was cancelled.")
    }

    private fun scroll(target: String?): ActionResult {
        val direction = target?.trim()?.lowercase() ?: "down"
        val root = rootInActiveWindow ?: return ActionResult(false, "No active window to scroll.")

        val scrollables = mutableListOf<AccessibilityNodeInfo>()
        findScrollableNodes(root, scrollables)
        val node = scrollables.firstOrNull()
        if (node != null) {
            val action = if (direction == "up") {
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            } else {
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            }
            val ok = node.performAction(action)
            recycleNodes(scrollables)
            return if (ok) ActionResult(true, "Scrolled $direction")
            else ActionResult(false, "Could not scroll $direction.")
        }

        // Gesture fallback
        recycleNodes(scrollables)
        return scrollByGesture(direction)
    }

    private fun scrollByGesture(direction: String): ActionResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            return ActionResult(false, "Scroll gesture requires Android 7.0+.")
        }
        val dm = resources.displayMetrics
        val width = dm.widthPixels.toFloat()
        val height = dm.heightPixels.toFloat()
        val startX = width / 2
        val startY = if (direction == "up") height * 0.3f else height * 0.7f
        val endY = if (direction == "up") height * 0.7f else height * 0.3f
        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(startX, endY)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 300))
            .build()
        val latch = java.util.concurrent.CountDownLatch(1)
        var success = false
        val dispatched = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) { success = true; latch.countDown() }
            override fun onCancelled(gestureDescription: GestureDescription?) { success = false; latch.countDown() }
        }, null)
        if (!dispatched) return ActionResult(false, "Could not dispatch scroll gesture.")
        try { latch.await(2, java.util.concurrent.TimeUnit.SECONDS) } catch (_: InterruptedException) {}
        return if (success) ActionResult(true, "Scrolled $direction")
        else ActionResult(false, "Scroll gesture cancelled.")
    }

    private fun doGlobal(action: Int, label: String): ActionResult {
        val ok = performGlobalAction(action)
        return if (ok) ActionResult(true, "$label performed.") else ActionResult(false, "Could not perform $label.")
    }

    private fun readScreen(): ActionResult {
        val root = rootInActiveWindow ?: return ActionResult(false, "No active window to read. Is Accessibility enabled?")
        val texts = mutableListOf<String>()
        collectText(root, texts, 0)
        val unique = texts.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        val combined = unique.take(80).joinToString(" | ")
        return if (combined.isBlank()) ActionResult(false, "No readable text found on screen.")
        else ActionResult(true, combined)
    }

    private fun collectText(node: AccessibilityNodeInfo, out: MutableList<String>, depth: Int) {
        if (depth > 30) return
        val text = node.text?.toString()
        val desc = node.contentDescription?.toString()
        if (!text.isNullOrBlank()) out.add(text)
        if (!desc.isNullOrBlank() && desc != text) out.add(desc)
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectText(child, out, depth + 1)
            child.recycle()
        }
    }

    private fun findNodesByText(node: AccessibilityNodeInfo, text: String, out: MutableList<AccessibilityNodeInfo>) {
        try {
            out.addAll(node.findAccessibilityNodeInfosByText(text))
        } catch (_: Exception) {}
    }

    private fun findScrollableNodes(node: AccessibilityNodeInfo, out: MutableList<AccessibilityNodeInfo>) {
        if (node.isScrollable) out.add(AccessibilityNodeInfo.obtain(node))
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findScrollableNodes(child, out)
            child.recycle()
        }
    }

    private fun collectAll(node: AccessibilityNodeInfo, out: MutableList<AccessibilityNodeInfo>) {
        out.add(AccessibilityNodeInfo.obtain(node))
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectAll(child, out)
            child.recycle()
        }
    }

    private fun recycleNodes(nodes: List<AccessibilityNodeInfo>) {
        for (n in nodes) {
            try { n.recycle() } catch (_: Exception) {}
        }
    }

    private fun parseCoordinates(text: String): Pair<Float, Float>? {
        val parts = text.split(",").map { it.trim() }
        if (parts.size != 2) return null
        val x = parts[0].toFloatOrNull() ?: return null
        val y = parts[1].toFloatOrNull() ?: return null
        return Pair(x, y)
    }

    companion object {
        private const val TAG = "JarvisA11y"
        private const val PLAY_STORE_PKG = "com.android.vending"
        private const val SCREEN_POLL_MS = 1800L
        private val STORE_NAMES = setOf(
            "play store", "playstore", "google play", "google play store", "com.android.vending"
        )

        @Volatile
        var instance: JarvisAccessibilityService? = null
            private set

        /** Whether Jarvis should keep observing the visible screen text automatically. */
        @Volatile
        var screenWatchEnabled: Boolean = true

        /** Last automatically observed visible screen text (from the latest non-Jarvis app). */
        @Volatile
        var liveScreenText: String = ""

        /** Package of the app that produced [liveScreenText]. */
        @Volatile
        var liveScreenPackage: String = ""

        /** Timestamp (ms) when [liveScreenText] was last captured. */
        @Volatile
        var liveScreenUpdatedAt: Long = 0L

        fun setScreenWatch(enabled: Boolean) {
            screenWatchEnabled = enabled
            if (!enabled) {
                liveScreenText = ""
                liveScreenPackage = ""
                liveScreenUpdatedAt = 0L
            }
        }

        fun freshScreenText(maxAgeMs: Long = 10 * 60 * 1000L): String {
            if (!screenWatchEnabled) return ""
            val age = System.currentTimeMillis() - liveScreenUpdatedAt
            return if (age in 0..maxAgeMs) liveScreenText else ""
        }

        fun isEnabled(): Boolean = instance != null

        fun openAccessibilitySettings(context: android.content.Context) {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }

        fun openOverlaySettings(context: android.content.Context) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                android.net.Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }

        /** Opens the Android "Modify system settings" grant screen (needed for brightness control). */
        fun openWriteSettings(context: android.content.Context) {
            try {
                val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                    data = android.net.Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            } catch (_: Exception) {
                try {
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    )
                } catch (_: Exception) {}
            }
        }
    }
}

data class ActionResult(val success: Boolean, val message: String)
