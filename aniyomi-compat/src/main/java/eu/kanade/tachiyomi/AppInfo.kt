package eu.kanade.tachiyomi

/** Used by extensions. Stands in for Animetail's AppInfo. */
@Suppress("UNUSED")
object AppInfo {
    fun getVersionCode(): Int = 1
    fun getVersionName(): String = "1.0"
    fun getSupportedImageMimeTypes(): List<String> =
        listOf("image/jpeg", "image/png", "image/gif", "image/webp")
}
