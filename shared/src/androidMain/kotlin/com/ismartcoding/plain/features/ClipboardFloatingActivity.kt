package com.ismartcoding.plain.features

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.view.WindowManager

// Android 10 and newer require window focus for background clipboard reads.
class ClipboardFloatingActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(View(this))
        window.apply {
            attributes = attributes.apply {
                dimAmount = 0f
                flags = flags or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            ClipboardWatcher.handleFocusGained()
            finish()
        }
    }
}
