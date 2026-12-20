package com.jarvis.assistant.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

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

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.i(TAG, "Jarvis AccessibilityService connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // We don't need to react to events continuously; actions are invoked on demand.
        // This can be extended to track the current foreground app if desired.
    }

    override fun onInterrupt() {
        Log.w(TAG, "Jarvis AccessibilityService interrupted")
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    fun performAction(name: String, target: String?): ActionResult {
        return when (name.lowercase()) {
            "open_app" -> openApp(target)
            "click_text" -> clickByText(target)
            "scroll" -> scroll(target)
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
            "open_settings" -> openSystemSettings()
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

    private fun openSystemSettings(): ActionResult {
        return try {
            val intent = Intent(Settings.ACTION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
            ActionResult(true, "Opened Settings")
        } catch (e: Exception) {
            ActionResult(false, "Could not open Settings: ${e.message}")
        }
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

        @Volatile
        var instance: JarvisAccessibilityService? = null
            private set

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
    }
}

data class ActionResult(val success: Boolean, val message: String)
