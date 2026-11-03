package com.player1.app.ui.screens.player

import android.content.pm.ActivityInfo

/**
 * Shape of a video from its decoded size: width scaled by the pixel aspect ratio, swapped for a
 * 90/270 degree unapplied rotation. Null while the size is unknown.
 */
internal fun videoShapeLandscape(width: Int, height: Int, rotationDegrees: Int = 0, pixelRatio: Float = 1f): Boolean? {
    if (width <= 0 || height <= 0) return null
    var w = width * (if (pixelRatio > 0f) pixelRatio else 1f)
    var h = height.toFloat()
    if (rotationDegrees == 90 || rotationDegrees == 270) { val t = w; w = h; h = t }
    return w >= h
}

/**
 * The orientation to request, or null to leave it as is (locked on a video whose shape is still unknown).
 * Locked: follow the video's shape (portrait / sensor-landscape) unless the user locked at the current
 * orientation for this video ([holdCurrent]). Unlocked: follow the sensor whatever the shape.
 */
internal fun resolvePlayerOrientation(locked: Boolean, videoLandscape: Boolean?, holdCurrent: Boolean): Int? = when {
    !locked -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
    holdCurrent -> ActivityInfo.SCREEN_ORIENTATION_LOCKED
    videoLandscape == null -> null
    videoLandscape -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    else -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
}

/** The menu offers the rotation item only when the bar button is not enabled (no duplicate). */
internal fun showRotationLockInMenu(visibleNavButtons: List<String>): Boolean = "rotation_lock" !in visibleNavButtons
