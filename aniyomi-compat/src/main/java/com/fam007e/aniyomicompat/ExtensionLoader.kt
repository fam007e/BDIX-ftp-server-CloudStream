package com.fam007e.aniyomicompat

// Condensed from the loader in Aniyomi/Animetail and CranberrySoup/AniyomiCompat (Apache-2.0).

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import dalvik.system.DelegateLastClassLoader
import dalvik.system.PathClassLoader
import eu.kanade.tachiyomi.animesource.AnimeSource
import eu.kanade.tachiyomi.animesource.AnimeSourceFactory

private const val TAG = "AniyomiCompat"
private const val FEATURE = "tachiyomi.animeextension"
private const val META_CLASS = "tachiyomi.animeextension.class"
private const val META_FACTORY = "tachiyomi.animeextension.factory"
private const val META_NSFW = "tachiyomi.animeextension.nsfw"
private val META_LIB = listOf(
    "aniyomix.extensionLib",
    "tachiyomix.extensionLib",
    "tachiyomi.animeextension.lib",
)
private val LIB_VERSIONS = 12.0..17.0

class LoadedExtension(
    val pkgName: String,
    val isNsfw: Boolean,
    val sources: List<AnimeSource>,
)

object ExtensionLoader {

    fun loadAll(context: Context): List<LoadedExtension> {
        val manager = context.packageManager
        val flags = PackageManager.GET_CONFIGURATIONS or PackageManager.GET_META_DATA
        @Suppress("DEPRECATION")
        val packages = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            manager.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            manager.getInstalledPackages(flags)
        }

        return packages
            .filter { pkg -> pkg.reqFeatures.orEmpty().any { it.name == FEATURE } }
            .mapNotNull { pkg ->
                // One broken extension must not take the others, or CloudStream, down with it.
                try {
                    load(context, pkg)
                } catch (e: Throwable) {
                    Log.e(TAG, "Failed to load ${pkg.packageName}", e)
                    null
                }
            }
    }

    private fun load(context: Context, pkg: PackageInfo): LoadedExtension? {
        val appInfo = pkg.applicationInfo ?: return null
        val meta = appInfo.metaData ?: return null

        @Suppress("DEPRECATION")
        val lib = META_LIB.firstNotNullOfOrNull { meta.get(it)?.toString()?.toDoubleOrNull() }
            ?: pkg.versionName?.substringBeforeLast('.')?.toDoubleOrNull()
        if (lib == null || lib !in LIB_VERSIONS) {
            Log.w(TAG, "${pkg.packageName}: unsupported extension lib $lib")
            return null
        }

        val loader = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            DelegateLastClassLoader(appInfo.sourceDir, null, context.classLoader)
        } else {
            PathClassLoader(appInfo.sourceDir, null, context.classLoader)
        }

        val classNames = meta.getString(META_FACTORY) ?: meta.getString(META_CLASS) ?: return null
        val sources = classNames.split(";").flatMap { raw ->
            val name = raw.trim().let { if (it.startsWith(".")) pkg.packageName + it else it }
            when (val instance = Class.forName(name, false, loader).getDeclaredConstructor().newInstance()) {
                is AnimeSource -> listOf(instance)
                is AnimeSourceFactory -> instance.createSources()
                else -> error("Unknown source class ${instance.javaClass}")
            }
        }

        return LoadedExtension(pkg.packageName, meta.getInt(META_NSFW) == 1, sources)
    }
}
