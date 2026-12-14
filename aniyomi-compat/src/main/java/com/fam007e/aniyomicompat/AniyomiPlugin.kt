package com.fam007e.aniyomicompat

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.os.Build
import android.util.Log
import com.lagradost.cloudstream3.plugins.Plugin
import dalvik.system.BaseDexClassLoader
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.network.JavaScriptEngine
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.serialization.json.Json
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.addSingleton
import java.io.File

/** Entry point. The loader plugin instantiates this class by name after adding the APK to the classpath. */
class AniyomiPlugin : Plugin() {

    override fun load(context: Context) {
        val app = context.applicationContext as Application
        addNativeLibraries(context)

        // Extensions resolve these through Injekt.
        Injekt.addSingleton(app)
        Injekt.addSingleton(
            Json {
                ignoreUnknownKeys = true
                explicitNulls = false
            },
        )
        Injekt.addSingleton(NetworkHelper(app))
        Injekt.addSingleton(JavaScriptEngine(app))

        ExtensionLoader.loadAll(app).forEach { extension ->
            val sources = extension.sources.filterIsInstance<AnimeCatalogueSource>()
            sources.forEach {
                registerMainAPI(SourceApi(app, it, extension.pkgName, extension.isNsfw, sources.size > 1))
            }
        }
    }

    /**
     * Only dex is added by the loader, so native libraries (QuickJS) need their own search path.
     * This is a hidden API: if a device blocks it, everything except QuickJS sources still works.
     */
    @SuppressLint("DiscouragedPrivateApi", "PrivateApi")
    private fun addNativeLibraries(context: Context) {
        try {
            val apk = File(context.filesDir, "AniyomiCompatFam/AniyomiCompat.apk")
            val field = BaseDexClassLoader::class.java.getDeclaredField("pathList").apply { isAccessible = true }
            val pathList = field.get(context.classLoader)!!
            val method = pathList.javaClass.getDeclaredMethod("addNativePath", Collection::class.java)
            method.isAccessible = true
            method.invoke(pathList, listOf("${apk.absolutePath}!/lib/${Build.SUPPORTED_ABIS.first()}"))
        } catch (e: Throwable) {
            Log.w("AniyomiCompat", "Could not add native library path; QuickJS sources will fail", e)
        }
    }
}
