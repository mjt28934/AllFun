package uy.kohesive.injekt.api;

import android.app.Application;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;

/**
 * Captures the type argument of an anonymous subclass, e.g.
 * {@code new FullTypeReference<Application>() {}}.
 *
 * Extension code is minified, so the generic signature is sometimes stripped. In that case we
 * fall back to {@link Application}, which is the only type extensions ever request.
 */
@SuppressWarnings("unused")
public abstract class FullTypeReference<T> {

    public Type getType() {
        Type superclass = getClass().getGenericSuperclass();
        if (superclass instanceof ParameterizedType) {
            Type[] arguments = ((ParameterizedType) superclass).getActualTypeArguments();
            if (arguments.length == 1) return arguments[0];
        }
        return Application.class;
    }
}
