package androidx.preference;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;

/** In-memory root node of an extension's settings screen. */
@SuppressWarnings("unused")
public class PreferenceScreen {

    private final Context context;
    private final List<Preference> preferences = new ArrayList<>();

    public PreferenceScreen() {
        this(null);
    }

    public PreferenceScreen(Context context) {
        this.context = context;
    }

    public boolean addPreference(Preference preference) {
        if (preference == null) return false;
        preferences.add(preference);
        return true;
    }

    public Context getContext() {
        return context;
    }

    public int getPreferenceCount() {
        return preferences.size();
    }

    public Preference getPreference(int index) {
        return preferences.get(index);
    }

    public List<Preference> getPreferences() {
        return preferences;
    }
}
