package uy.kohesive.injekt;

import android.app.Application;

import eu.kanade.tachiyomi.host.TachiyomiHost;

/** Backs the Injekt shim with the Lorebox application instance and shared extension services. */
public final class InjektHost {

    private InjektHost() {}

    public static Application application() {
        try {
            return (Application) TachiyomiHost.INSTANCE.getContext();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Shared network client used by extension sources (`Injekt.get<NetworkHelper>()`). */
    public static Object network() {
        try {
            return TachiyomiHost.INSTANCE.getNetwork();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * Shared JSON instance (`keiyoushi.utils.jsonInstance`). Keiyoushi's core reads this once into
     * a static field when the extension class loads, so it must be non-null from the start.
     */
    public static Object json() {
        try {
            return TachiyomiHost.INSTANCE.getJson();
        } catch (RuntimeException e) {
            return null;
        }
    }
}
