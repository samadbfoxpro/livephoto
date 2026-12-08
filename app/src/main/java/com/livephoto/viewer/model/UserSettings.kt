package com.livephoto.viewer.model

/**
 * Defines what happens when a new photo arrives while the user is browsing older photos.
 */
enum class NewPhotoBehavior {
    /** Show a top banner asking to view or dismiss the new photo. */
    NOTIFY_BANNER,
    /** Automatically jump to the new photo immediately. */
    AUTO_SWITCH
}

/**
 * Defines how photos are scaled on the screen.
 */
enum class PhotoScaleMode {
    FIT,
    CROP
}

/**
 * Selectable alert sound profiles when a new photo arrives.
 */
enum class AlertSoundType(val displayName: String) {
    SOFT_CHIME("زنگ ملایم"),
    WATER_DROP("قطره آب"),
    CAMERA_SHUTTER("شاتر دوربین"),
    BELL_DING("زنگ تک‌نت"),
    TRIPLE_ARPEGGIO("ملودی سه‌نتی")
}

/**
 * Persisted user preferences for LivePhoto viewer.
 */
data class UserSettings(
    val newPhotoBehavior: NewPhotoBehavior = NewPhotoBehavior.NOTIFY_BANNER,
    val soundEnabled: Boolean = true,
    val soundType: AlertSoundType = AlertSoundType.SOFT_CHIME,
    val soundVolume: Float = 0.8f,
    val vibrationEnabled: Boolean = true,
    val vibrationIntensity: Float = 0.7f,
    val keepScreenOn: Boolean = true,
    val showInfoBar: Boolean = true,
    val scaleMode: PhotoScaleMode = PhotoScaleMode.FIT
)
