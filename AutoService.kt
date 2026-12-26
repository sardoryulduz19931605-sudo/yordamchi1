package uz.yordamchi

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class AutoService : AccessibilityService() {
    companion object {
        var message = ""
        var until = 0L
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (System.currentTimeMillis() > until) return
        val root = rootInActiveWindow ?: return
        if (root.packageName != "org.telegram.messenger") return
        // Faqat maydonda aynan tasdiqlangan matn turgan bo‘lsa yuboradi
        if (find(root) { it.isEditable && it.text?.toString() == message } == null) return
        val send = find(root) {
            it.contentDescription?.toString() in listOf("Send", "Отправить", "Yuborish")
        } ?: return
        if (send.performAction(AccessibilityNodeInfo.ACTION_CLICK)) until = 0
    }

    private fun find(node: AccessibilityNodeInfo, ok: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        if (ok(node)) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            find(child, ok)?.let { return it }
        }
        return null
    }

    override fun onInterrupt() {}
}
