package com.fam007e.aniyomi

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.DialogFragment
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceScreen
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.plugins.Plugin
import dalvik.system.BaseDexClassLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File

private const val TAG = "AniyomiProvider"
private const val APK_URL =
    "https://github.com/fam007e/BDIX-ftp-server-CloudStream/raw/compat/AniyomiCompat.apk"
private const val ENTRY = "com.fam007e.aniyomicompat.AniyomiPlugin"
private const val PREFS = "aniyomi_compat"
private const val ETAG_KEY = "compat_apk_etag"

private fun apkFile(context: Context) = File(context.filesDir, "AniyomiCompatFam/AniyomiCompat.apk")

private fun Context.activity(): AppCompatActivity? = when (this) {
    is AppCompatActivity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

private fun resolveThemeColor(context: Context, attr: Int, fallback: Int): Int {
    val tv = TypedValue()
    return if (context.theme.resolveAttribute(attr, tv, true)) tv.data else fallback
}

private fun toast(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

/** Downloads the compat APK once, loads it into CloudStream and offers the source settings. */
@CloudstreamPlugin
class AniyomiProviderPlugin : Plugin() {

    override fun load(context: Context) {
        openSettings = ::showMenu
        val apk = apkFile(context)
        if (!apk.exists()) {
            if (!runBlocking { download(context, force = true) }) {
                Log.e(TAG, "Compat APK is not available")
                return
            }
        } else {
            // Check for a newer compat APK in the background without blocking startup.
            CoroutineScope(Dispatchers.IO).launch {
                download(context, force = false)
            }
        }
        loadCompat(context, apk)
    }

    private suspend fun download(context: Context, force: Boolean = true): Boolean = withContext(Dispatchers.IO) {
        val target = apkFile(context)
        val temp = File(target.parentFile, "download.tmp")
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val savedEtag = if (!force && target.exists()) prefs.getString(ETAG_KEY, null) else null
        try {
            target.parentFile?.mkdirs()
            val headers = if (savedEtag != null) mapOf("If-None-Match" to savedEtag) else emptyMap()
            val response = app.get(APK_URL, headers = headers)
            if (response.code == 304) {
                return@withContext true
            }
            check(response.isSuccessful) { "HTTP ${response.code}" }
            response.body.byteStream().use { input -> temp.outputStream().use { input.copyTo(it) } }
            // Android 14 refuses to load writable dex files.
            temp.setReadOnly()
            target.delete()
            check(temp.renameTo(target)) { "rename failed" }
            response.headers["ETag"]?.let { prefs.edit().putString(ETAG_KEY, it).apply() }
            true
        } catch (e: Throwable) {
            Log.e(TAG, "Download failed", e)
            temp.delete()
            false
        }
    }

    @SuppressLint("DiscouragedPrivateApi")
    private fun loadCompat(context: Context, apk: File) {
        try {
            apk.setReadOnly()
            val loader = context.classLoader
            val field = BaseDexClassLoader::class.java.getDeclaredField("pathList").apply { isAccessible = true }
            val pathList = field.get(loader)!!
            val addDex = pathList.javaClass.getDeclaredMethod("addDexPath", String::class.java, File::class.java)
            addDex.isAccessible = true
            addDex.invoke(pathList, apk.absolutePath, null)

            val plugin = loader.loadClass(ENTRY).getDeclaredConstructor().newInstance() as Plugin
            // Sources must be owned by this plugin so CloudStream can unload them.
            plugin.filename = filename
            plugin.load(context)
        } catch (e: Throwable) {
            Log.e(TAG, "Could not load the compat APK", e)
        }
    }

    private fun configurableSources(): List<MainAPI> = synchronized(APIHolder.allProviders) {
        APIHolder.allProviders.toList()
    }.filter { api ->
        runCatching {
            api.javaClass.getMethod("canShowPreferenceScreen").invoke(api) == true
        }.getOrDefault(false)
    }

    private fun showMenu(context: Context) {
        val sources = configurableSources()
        val items = listOf("Update compat APK", "Episode order") + sources.map { it.name }
        AlertDialog.Builder(context)
            .setTitle("Aniyomi Compat")
            .setItems(items.toTypedArray()) { _, index ->
                when (index) {
                    0 -> CoroutineScope(Dispatchers.Main).launch {
                        val done = download(context)
                        toast(context, if (done) "Updated. Restart CloudStream." else "Download failed")
                    }
                    1 -> showOrder(context)
                    else -> showSource(context, sources[index - 2])
                }
            }
            .show()
    }

    private fun showOrder(context: Context) {
        val prefs = context.getSharedPreferences("aniyomi_compat", Context.MODE_PRIVATE)
        AlertDialog.Builder(context)
            .setTitle("Episode order")
            .setSingleChoiceItems(
                arrayOf("As the source gives it", "By episode number", "Reversed"),
                prefs.getInt("episode_order", 1),
            ) { dialog, index ->
                prefs.edit().putInt("episode_order", index).apply()
                dialog.dismiss()
            }
            .show()
    }

    private fun showSource(context: Context, api: MainAPI) {
        val activity = context.activity() ?: return
        val fm = activity.supportFragmentManager
        if (fm.isStateSaved) return
        (fm.findFragmentByTag(SETTINGS_DIALOG_TAG) as? DialogFragment)?.dismissAllowingStateLoss()
        SourceSettingsDialogFragment().apply { source = api }.show(fm, SETTINGS_DIALOG_TAG)
    }
}

private const val SETTINGS_DIALOG_TAG = "aniyomi_source_settings"

/**
 * Full-screen DialogFragment host for [SourceSettingsFragment].
 *
 * Hosting settings in a DialogFragment gives it its own Window above CloudStream's
 * source-picker BottomSheetDialog and keeps Back presses scoped to this dialog
 * instead of hitting MainActivity's Home-exit callback.
 */
class SourceSettingsDialogFragment : DialogFragment() {
    var source: MainAPI? = null
    private var containerId: Int = View.NO_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NO_TITLE, 0)
        if (source == null) {
            dismissAllowingStateLoss()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val ctx = requireContext()
        val bgColor = resolveThemeColor(ctx, android.R.attr.colorBackground, Color.BLACK)
        val fgColor = resolveThemeColor(ctx, android.R.attr.textColorPrimary, Color.WHITE)
        val dp = { v: Int ->
            TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()
        }

        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(16), dp(8))
        }

        val backAttr = TypedValue()
        val hasBackIcon = ctx.theme.resolveAttribute(android.R.attr.homeAsUpIndicator, backAttr, true) &&
            backAttr.resourceId != 0
        val backView: View = if (hasBackIcon) {
            ImageButton(ctx).apply {
                setImageResource(backAttr.resourceId)
                setColorFilter(fgColor)
                background = null
                contentDescription = "Back"
            }
        } else {
            TextView(ctx).apply {
                text = "←"
                textSize = 20f
                setTextColor(fgColor)
            }
        }
        backView.setPadding(dp(12), dp(8), dp(12), dp(8))
        backView.setOnClickListener { dismissAllowingStateLoss() }
        header.addView(backView)

        val title = TextView(ctx).apply {
            text = source?.name ?: "Settings"
            textSize = 18f
            setTextColor(fgColor)
            setPadding(dp(8), 0, 0, 0)
        }
        header.addView(title)

        val fragmentContainer = FrameLayout(ctx).apply {
            id = savedInstanceState?.getInt("container_id")?.takeIf { it != View.NO_ID }
                ?: View.generateViewId()
            containerId = id
        }

        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgColor)
            fitsSystemWindows = true
            addView(
                header,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
            addView(
                fragmentContainer,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    0,
                    1f,
                ),
            )
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val api = source ?: return
        if (savedInstanceState == null && containerId != View.NO_ID) {
            childFragmentManager.beginTransaction()
                .replace(containerId, SourceSettingsFragment().apply { source = api })
                .commitNowAllowingStateLoss()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("container_id", containerId)
    }

    override fun onStart() {
        super.onStart()
        val window = dialog?.window ?: return
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        window.setBackgroundDrawable(
            ColorDrawable(resolveThemeColor(requireContext(), android.R.attr.colorBackground, Color.BLACK)),
        )
    }
}

class SourceSettingsFragment : PreferenceFragmentCompat() {
    var source: MainAPI? = null

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        // source is null if Android recreated the fragment. Leave the screen empty then.
        val api = source ?: return
        // Extensions read their settings from their own preferences file, not the default one.
        preferenceManager.sharedPreferencesName =
            api.javaClass.getMethod("getPreferencesName").invoke(api) as String
        val screen = preferenceManager.createPreferenceScreen(requireContext())
        preferenceScreen = screen
        try {
            api.javaClass.getMethod("showPreferenceScreen", PreferenceScreen::class.java).invoke(api, screen)
        } catch (e: Throwable) {
            Log.e(TAG, "Settings for ${api.name} failed", e)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.setBackgroundColor(resolveThemeColor(view.context, android.R.attr.colorBackground, Color.BLACK))
        view.isClickable = true
    }
}
