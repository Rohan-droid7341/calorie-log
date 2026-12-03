package local.calorielog;

import android.app.AlertDialog;
import android.content.Context;
import android.text.InputFilter;
import android.text.InputType;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;

final class Inputs {
    private Inputs() {}

    static int dp(Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static EditText number(Context context, String hint, String value) {
        EditText field = new EditText(context);
        field.setSingleLine();
        field.setInputType(InputType.TYPE_CLASS_NUMBER);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(5)});
        field.setImeOptions(EditorInfo.IME_ACTION_DONE);
        field.setHint(hint);
        field.setText(value);
        field.setSelectAllOnFocus(true);
        return field;
    }

    static LinearLayout wrap(Context context, EditText... fields) {
        LinearLayout group = new LinearLayout(context);
        group.setOrientation(LinearLayout.VERTICAL);
        group.setPadding(dp(context, 24), dp(context, 10), dp(context, 24), dp(context, 4));
        for (EditText field : fields) group.addView(field);
        return group;
    }

    static Integer amount(EditText field, boolean allowZero) {
        String text = field.getText().toString().trim();
        try {
            int value = text.isEmpty() && allowZero ? 0 : Integer.parseInt(text);
            if (value >= (allowZero ? 0 : 1) && value <= LogStore.MAX_AMOUNT) return value;
        } catch (NumberFormatException ignored) {}
        field.setError("Enter " + (allowZero ? "0" : "1") + "–99,999 kcal");
        field.requestFocus();
        return null;
    }

    static void submit(AlertDialog dialog, EditText field, Runnable save) {
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(ignored -> save.run());
        field.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            if (dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled()) save.run();
            return true;
        });
        field.requestFocus();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
    }
}
