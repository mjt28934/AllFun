# Lorebox ProGuard rules.
#
# Komikku/Tachiyomi-format extensions are loaded as-is and link against the host classes by
# name, so the vendored `eu.kanade.tachiyomi.**` API and the Injekt shim must never be renamed.
# (Debug and release are currently not minified, but these rules keep a future minified build safe.)

-keep class eu.kanade.tachiyomi.** { *; }
-keep class uy.kohesive.injekt.** { *; }
-keep class androidx.preference.** { *; }

# Extension-lib 1.6 bases replace HttpSource's lazy headers delegate through reflection on the
# compiler-generated backing field.
-keepclassmembers class eu.kanade.tachiyomi.source.online.HttpSource {
    *** headers$delegate;
}
