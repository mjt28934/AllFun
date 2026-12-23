package androidx.preference;

import android.content.Context;
import android.widget.EditText;

/** In-memory text preference. */
@SuppressWarnings("unused")
public class EditTextPreference extends DialogPreference {

    private String text;
    private OnBindEditTextListener onBindEditTextListener;

    public EditTextPreference(Context context) {
        super();
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }

    public void setOnBindEditTextListener(OnBindEditTextListener onBindEditTextListener) {
        this.onBindEditTextListener = onBindEditTextListener;
    }

    OnBindEditTextListener getOnBindEditTextListener() {
        return onBindEditTextListener;
    }

    public interface OnBindEditTextListener {
        void onBindEditText(EditText editText);
    }
}
