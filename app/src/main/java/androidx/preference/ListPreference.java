package androidx.preference;

import android.content.Context;

/** In-memory single-choice list preference. */
@SuppressWarnings("unused")
public class ListPreference extends Preference {

    private CharSequence[] entries;
    private CharSequence[] entryValues;
    private String value;

    public ListPreference(Context context) {
        super();
    }

    public CharSequence[] getEntries() {
        return entries;
    }

    public void setEntries(CharSequence[] entries) {
        this.entries = entries;
    }

    public int findIndexOfValue(String value) {
        if (value == null || entryValues == null) return -1;
        for (int i = 0; i < entryValues.length; i++) {
            if (value.equals(entryValues[i] == null ? null : entryValues[i].toString())) return i;
        }
        return -1;
    }

    public CharSequence[] getEntryValues() {
        return entryValues;
    }

    public void setEntryValues(CharSequence[] entryValues) {
        this.entryValues = entryValues;
    }

    public void setValueIndex(int index) {
        if (entryValues != null && index >= 0 && index < entryValues.length) {
            value = entryValues[index] == null ? null : entryValues[index].toString();
        }
    }

    public String getValue() {
        return value;
    }

    public void setValue(String value) {
        this.value = value;
    }
}
