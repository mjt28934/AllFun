package androidx.preference;

/** In-memory dialog preference base. */
@SuppressWarnings("unused")
public abstract class DialogPreference extends Preference {

    private CharSequence dialogTitle;
    private CharSequence dialogMessage;

    public CharSequence getDialogTitle() {
        return dialogTitle;
    }

    public void setDialogTitle(CharSequence dialogTitle) {
        this.dialogTitle = dialogTitle;
    }

    public CharSequence getDialogMessage() {
        return dialogMessage;
    }

    public void setDialogMessage(CharSequence dialogMessage) {
        this.dialogMessage = dialogMessage;
    }
}
