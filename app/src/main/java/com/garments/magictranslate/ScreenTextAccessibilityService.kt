package com.garments.magictranslate

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

data class ScreenTextBlock(val text: String, val bounds: Rect)

class ScreenTextAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile
        var instance: ScreenTextAccessibilityService? = null

        @Volatile
        var visibleBlocks: List<ScreenTextBlock> = emptyList()

        @Volatile
        var activeInputNode: AccessibilityNodeInfo? = null

        @Volatile
        var activeInputBounds: Rect? = null

        fun refreshLive() {
            instance?.scanActiveWindow()
        }

        fun getEditableText(): String {
            refreshLive()
            val node = activeInputNode ?: return ""
            val raw = node.text?.toString()?.trim() ?: ""
            val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) node.hintText?.toString()?.trim() ?: "" else ""
            if (raw.isEmpty() || raw == hint) return ""
            if (raw.equals("Message", true) || raw.equals("Type a message", true) || raw.equals("Write a message...", true) || raw.equals("Aa", true)) {
                return ""
            }
            return raw
        }

        fun setEditableText(ctx: Context, newText: String): Boolean {
            refreshLive()
            val node = activeInputNode ?: return false
            node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, newText)
            }
            if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
                return true
            }
            // Fallback: copy to clipboard and paste into the active input box
            return try {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("magic_reply", newText))
                node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            } catch (_: Exception) {
                false
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: ""
        if (pkg == "com.garments.magictranslate" || pkg == "com.android.systemui") return
        scanActiveWindow()
    }

    fun scanActiveWindow() {
        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString() ?: ""
        if (pkg == "com.garments.magictranslate" || pkg == "com.android.systemui") return

        val list = mutableListOf<ScreenTextBlock>()
        var foundInput: AccessibilityNodeInfo? = null
        var foundRect: Rect? = null
        collectBlocks(root, list) { inp, r ->
            foundInput = inp
            foundRect = r
        }
        if (list.isNotEmpty()) visibleBlocks = list
        if (foundInput != null) {
            activeInputNode = foundInput
            activeInputBounds = foundRect
        }
    }

    private fun collectBlocks(
        node: AccessibilityNodeInfo,
        list: MutableList<ScreenTextBlock>,
        onInputFound: (AccessibilityNodeInfo, Rect) -> Unit
    ) {
        if (node.isEditable) {
            val r = Rect()
            node.getBoundsInScreen(r)
            onInputFound(node, r)
        } else {
            val txt = node.text?.toString()?.trim()
            if (!txt.isNullOrEmpty() && txt.length >= 2) {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                if (rect.width() > 50 && rect.height() > 24 && rect.top > 140) {
                    list.add(ScreenTextBlock(txt, rect))
                }
            }
        }
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { collectBlocks(it, list, onInputFound) }
        }
    }

    override fun onInterrupt() {}
}
