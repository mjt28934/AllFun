package uy.kohesive.injekt.api;

import java.lang.reflect.Type;

/**
 * Minimal host-side stand-in for the Injekt dependency scope used by Tachiyomi-style
 * extensions. Extensions only ask it for the host {@link android.app.Application}; everything
 * else resolves to null instead of crashing.
 */
public interface InjektFactory {
    Object getInstance(Type type);
}
