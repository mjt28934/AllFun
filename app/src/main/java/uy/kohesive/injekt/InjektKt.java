package uy.kohesive.injekt;

import uy.kohesive.injekt.api.InjektScope;

/** Entry point matching Injekt's top-level `injekt` property (`InjektKt.getInjekt()`). */
public final class InjektKt {

    private static final InjektScope SCOPE = new InjektScope() {};

    private InjektKt() {}

    public static InjektScope getInjekt() {
        return SCOPE;
    }
}
