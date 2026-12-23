package androidx.preference;

import android.content.Context;

import java.util.HashSet;
import java.util.Set;

/** In-memory multi-choice list preference. */
@SuppressWarnings("unused")
public class MultiSelectListPreference extends DialogPreference {

    private CharSequence[] entries;
    private CharSequence[] entryValues;
    private Set<String> values = new HashSet<>();

    public MultiSelectListPreference(Context context) {
        super();
    }

    public void setEntries(CharSequence[] entries) {
        this.entries = entries;
    }

    public CharSequence[] getEntries() {
        return entries;
    }

    public void setEntryValues(CharSequence[] entryValues) {
        this.entryValues = entryValues;
    }

    public CharSequence[] getEntryValues() {
        return entryValues;
    }

    public void setValues(Set<String> values) {
        this.values = values == null ? new HashSet<>() : new HashSet<>(values);
    }

    public Set<String> getValues() {
        return values;
    }

    public int findIndexOfValue(String value) {
        if (value == null || entryValues == null) return -1;
        for (int i = 0; i < entryValues.length; i++) {
            if (value.equals(entryValues[i] == null ? null : entryValues[i].toString())) return i;
        }
        return -1;
    }
}
