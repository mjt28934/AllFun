package androidx.preference;

import android.content.Context;

/** In-memory two-state (switch/checkbox) preference. */
@SuppressWarnings("unused")
public class TwoStatePreference extends Preference {

    private boolean checked;
    private CharSequence summaryOn;
    private CharSequence summaryOff;
    private boolean disableDependentsState;

    public TwoStatePreference(Context context) {
        super();
    }

    public boolean isChecked() {
        return checked;
    }

    public void setChecked(boolean checked) {
        this.checked = checked;
    }

    public CharSequence getSummaryOn() {
        return summaryOn;
    }

    public void setSummaryOn(CharSequence summary) {
        this.summaryOn = summary;
    }

    public CharSequence getSummaryOff() {
        return summaryOff;
    }

    public void setSummaryOff(CharSequence summary) {
        this.summaryOff = summary;
    }

    public boolean getDisableDependentsState() {
        return disableDependentsState;
    }

    public void setDisableDependentsState(boolean disableDependentsState) {
        this.disableDependentsState = disableDependentsState;
    }
}
