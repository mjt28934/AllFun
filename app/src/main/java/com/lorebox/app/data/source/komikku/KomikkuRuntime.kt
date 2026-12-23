package com.lorebox.app.data.source.komikku

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.lorebox.app.data.SourceException
import dalvik.system.DexClassLoader
import eu.kanade.tachiyomi.host.TachiyomiHost
import eu.kanade.tachiyomi.source.SourceFactory
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** How explicit an extension's content is, as declared by its repository and APK metadata. */
enum class ContentWarning(val level: Int, val label: String) {
    SAFE(0, "Safe"),
    MIXED(1, "Mixed"),
    NSFW(2, "NSFW");

    companion object {
        fun fromLevel(level: Int): ContentWarning = entries.firstOrNull { it.level == level } ?: SAFE

        /** Accepts the repository's `CONTENT_WARNING_*` strings as well as plain names. */
        fun fromRepo(value: String?): ContentWarning = when (value?.uppercase().orEmpty()) {
            "CONTENT_WARNING_NSFW", "NSFW" -> NSFW
            "CONTENT_WARNING_MIXED", "MIXED" -> MIXED
            else -> SAFE
        }
    }
}

/**
 * Loads Komikku/Tachiyomi-format extension APKs that the user installed from the in-app store.
 *
 * The APK is downloaded to app-private storage and executed straight from that file with a
 * [DexClassLoader]; it is never installed as an Android package, so no system install
 * permission is involved. Only the factory class (kept unobfuscated by the extension
 * repositories) is looked up by name.
 */
object KomikkuRuntime {

    private const val LOG_TAG = "KomikkuRuntime"
    private const val DIR_EXTENSIONS = "extensions"
    private const val KEY_NAME = "tachiyomix.name"
    private const val KEY_FACTORY = "tachiyomi.extension.class"
    private const val KEY_NSFW = "tachiyomi.extension.nsfw"
    private const val KEY_CONTENT_WARNING = "tachiyomix.contentWarning"
    private const val KEY_EXTENSION_LIB = "tachiyomix.extensionLib"

    @Volatile
    private var appContext: Context? = null

    private val lock = Any()
    private val loaded = ConcurrentHashMap<String, LoadedExtension>()

    /** Metadata read from an extension APK's manifest. */
    data class ApkMeta(
        val packageName: String,
        val versionName: String,
        val versionCode: Long,
        val name: String,
        val factoryClass: String,
        val contentWarning: ContentWarning,
        val extensionLib: Float,
    )

    /** A loaded extension and the live source instances its factory created. */
    class LoadedExtension(
        val packageName: String,
        val name: String,
        val versionName: String,
        val versionCode: Long,
        val contentWarning: ContentWarning,
        val extensionLib: Float,
        val sources: List<eu.kanade.tachiyomi.source.Source>,
        /** Keeps the class loader alive for as long as the extension is loaded. */
        val loader: ClassLoader,
    )

    fun install(context: Context) {
        if (appContext != null) return
        val app = context.applicationContext
        appContext = app
        TachiyomiHost.install(app)
    }

    /** Call once from Application.onCreate so extensions can use the host network stack. */
    fun ensureInstalled(context: Context) = install(context)

    private fun requireContext(): Context =
        appContext ?: throw SourceException("Extension support isn't ready yet. Restart Lorebox and try again.")

    fun extensionsDir(): File = File(requireContext().filesDir, DIR_EXTENSIONS).apply { mkdirs() }

    fun apkFile(packageName: String): File = File(extensionsDir(), "$packageName.apk")

    fun isDownloaded(packageName: String): Boolean = apkFile(packageName).isFile

    /** Reads package name, version and extension metadata from an APK's manifest. */
    fun readApkMeta(apk: File): ApkMeta? {
        val context = appContext ?: return null
        val pm = context.packageManager
        val info = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apk.path, PackageManager.PackageInfoFlags.of(PackageManager.GET_META_DATA.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apk.path, PackageManager.GET_META_DATA)
            }
        } catch (t: Throwable) {
            null
        } ?: return null
        val appInfo = info.applicationInfo ?: return null
        val meta = appInfo.metaData ?: return null

        val packageName = info.packageName ?: return null
        val factory = meta.getString(KEY_FACTORY)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val factoryClass = if (factory.startsWith(".")) packageName + factory else factory

        val name = meta.getString(KEY_NAME)?.takeIf { it.isNotBlank() }
            ?: runCatching { appInfo.loadLabel(pm)?.toString() }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: packageName

        val warning = when (val raw = meta.get(KEY_CONTENT_WARNING)) {
            null -> if (intOf(meta.get(KEY_NSFW)) == 1) ContentWarning.NSFW else ContentWarning.SAFE
            else -> ContentWarning.fromLevel(intOf(raw))
        }
        val extensionLib = when (val raw = meta.get(KEY_EXTENSION_LIB)) {
            is Number -> raw.toFloat()
            null -> 0f
            else -> raw.toString().toFloatOrNull() ?: 0f
        }

        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }

        return ApkMeta(
            packageName = packageName,
            versionName = info.versionName.orEmpty(),
            versionCode = versionCode,
            name = name,
            factoryClass = factoryClass,
            contentWarning = warning,
            extensionLib = extensionLib,
        )
    }

    private fun intOf(raw: Any?): Int = when (raw) {
        is Number -> raw.toInt()
        is String -> raw.toIntOrNull() ?: 0
        is Boolean -> if (raw) 1 else 0
        else -> 0
    }

    /**
     * Loads the extension with this package name, reusing the live instance when it is already
     * loaded. Throws [SourceException] with a readable message if the APK is missing or cannot run.
     */
    fun load(packageName: String): LoadedExtension = synchronized(lock) {
        loaded[packageName]?.let { return it }
        val context = requireContext()
        val apk = apkFile(packageName)
        if (!apk.isFile) {
            throw SourceException("This extension isn't on this device any more. Reinstall it from the store.")
        }
        val meta = readApkMeta(apk)
            ?: throw SourceException("Lorebox couldn't read this extension file. Try installing it again.")
        if (meta.packageName != packageName) {
            throw SourceException("The extension file doesn't match what the store offered. Try installing it again.")
        }

        // Android 14+ refuses to load writable dex files (W^X); make it read-only first.
        apk.setReadOnly()

        val codeDir = File(context.codeCacheDir, "$DIR_EXTENSIONS/${packageName.hashCode().toUInt()}").apply { mkdirs() }
        val loader = try {
            DexClassLoader(apk.path, codeDir.path, null, SourceFactory::class.java.classLoader)
        } catch (t: Throwable) {
            throw SourceException("This extension couldn't be prepared for use on this device.")
        }

        // Extension packages come in two shapes, both named by `tachiyomi.extension.class`:
        //  - older ones (and some 1.6 ones like MangaDex) point at a SourceFactory that creates
        //    the sources, often several per-language ones;
        //  - newer 1.6 ones point at `keiyoushi.source.Generated`, which IS the source: a
        //    concrete HttpSource subclass built from the @Source-annotated functions in the APK.
        val entry = try {
            val clazz = loader.loadClass(meta.factoryClass)
            clazz.getDeclaredConstructor().newInstance()
        } catch (t: Throwable) {
            android.util.Log.w(LOG_TAG, "extension entry point failed for $packageName", t)
            throw SourceException(
                "This extension couldn't be started (${t.javaClass.simpleName}). It may have been built for a newer extension library than Lorebox provides.",
            )
        }

        val sources = try {
            when (entry) {
                is SourceFactory -> entry.createSources()
                is eu.kanade.tachiyomi.source.Source -> listOf(entry)
                else -> throw SourceException("This extension doesn't use the Komikku extension format Lorebox supports.")
            }.filter { it is eu.kanade.tachiyomi.source.CatalogueSource }
        } catch (e: SourceException) {
            throw e
        } catch (t: Throwable) {
            android.util.Log.w(LOG_TAG, "createSources failed for $packageName", t)
            throw SourceException("This extension failed while starting its sources (${t.javaClass.simpleName}).")
        }
        if (sources.isEmpty()) {
            throw SourceException("This extension didn't provide any browseable sources.")
        }

        val ext = LoadedExtension(
            packageName = packageName,
            name = meta.name,
            versionName = meta.versionName,
            versionCode = meta.versionCode,
            contentWarning = meta.contentWarning,
            extensionLib = meta.extensionLib,
            sources = sources,
            loader = loader,
        )
        loaded[packageName] = ext
        ext
    }

    /** Drops a loaded extension from memory (used before the APK is replaced or deleted). */
    fun unload(packageName: String) {
        synchronized(lock) { loaded.remove(packageName) }
    }

    /** Deletes the extension's APK and its optimized code cache. */
    fun remove(packageName: String) {
        unload(packageName)
        runCatching { apkFile(packageName).delete() }
        runCatching {
            val codeDir = File(requireContext().codeCacheDir, "$DIR_EXTENSIONS/${packageName.hashCode().toUInt()}")
            codeDir.deleteRecursively()
        }
    }
}
