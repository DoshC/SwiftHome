package dev.swifthome.launcher

import android.content.ComponentName
import android.graphics.drawable.Drawable

/** A launchable app shown on the home screen. */
data class AppEntry(
    val label: String,
    val component: ComponentName,
    val icon: Drawable,
    /** True when [icon] is a 16:9 TV banner (can be cropped edge to edge). */
    val isBanner: Boolean,
)
