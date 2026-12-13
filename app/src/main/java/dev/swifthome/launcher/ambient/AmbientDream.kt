package dev.swifthome.launcher.ambient

import android.service.dreams.DreamService
import android.view.KeyEvent
import dev.swifthome.launcher.R

/**
 * SwiftHome screensaver (Android "Daydream"): the ambient landscapes view.
 * Interactive: LEFT/RIGHT browse the trending titles, OK opens one, any other
 * key wakes the TV like a normal screensaver.
 */
class AmbientDream : DreamService() {

    private var ambient: AmbientController? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = true
        isFullscreen = true
        isScreenBright = true
        setContentView(R.layout.dream_ambient)
        ambient = AmbientController(window.decorView)
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        ambient?.start()
    }

    override fun onDreamingStopped() {
        ambient?.stop()
        super.onDreamingStopped()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val a = ambient
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (event.action != KeyEvent.ACTION_DOWN) return true
                if (a?.browse(event.keyCode) == true) return true
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                if (event.action != KeyEvent.ACTION_UP) return true
                if (a?.openCurrentPick() == true) {
                    finish()
                    return true
                }
            }
        }
        if (event.action == KeyEvent.ACTION_UP) finish()
        return true
    }
}
