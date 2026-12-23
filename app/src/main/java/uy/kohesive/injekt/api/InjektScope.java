package uy.kohesive.injekt.api;

import android.app.Application;

import java.lang.reflect.Type;

import uy.kohesive.injekt.InjektHost;

/**
 * Host-side stand-in for the Injekt scope used by Tachiyomi-style extensions.
 *
 * <p>Only the handful of services that extension bases actually resolve through Injekt are
 * provided: the {@link Application}, the shared {@code NetworkHelper} and the shared
 * {@code kotlinx.serialization.json.Json}. Anything else resolves to null.
 */
public interface InjektScope extends InjektFactory {

    String NETWORK_HELPER = "eu.kanade.tachiyomi.network.NetworkHelper";
    String JSON = "kotlinx.serialization.json.Json";

    @Override
    default Object getInstance(Type type) {
        if (!(type instanceof Class)) return null;
        Class<?> raw = (Class<?>) type;
        if (Application.class.isAssignableFrom(raw)) {
            return InjektHost.application();
        }
        String name = raw.getName();
        if (NETWORK_HELPER.equals(name)) {
            return InjektHost.network();
        }
        if (JSON.equals(name)) {
            return InjektHost.json();
        }
        return null;
    }
}
