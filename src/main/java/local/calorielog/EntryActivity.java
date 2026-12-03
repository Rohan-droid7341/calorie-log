package local.calorielog;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

public final class EntryActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Palette palette = Palette.get(LogStore.get(this).theme());
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(dp(20), dp(19), dp(20), dp(14));
        sheet.setBackground(rounded(palette.surfaceColor, 22));

        TextView title = new TextView(this);
        title.setText("Custom amount");
        title.setTextSize(23);
        title.setTextColor(palette.ink);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        sheet.addView(title);

        LinearLayout input = new LinearLayout(this);
        input.setGravity(Gravity.CENTER_VERTICAL);
        input.setPadding(dp(12), 0, dp(12), 0);
        input.setBackground(rounded(palette.buttonColor, 12));
        EditText field = Inputs.number(this, "Calories", state == null ? "" : state.getString("amount", ""));
        field.setId(android.R.id.input);
        field.setContentDescription("Calories");
        field.setBackgroundColor(Color.TRANSPARENT);
        field.setTextColor(palette.ink);
        field.setHintTextColor(palette.muted);
        field.setTextSize(24);
        input.addView(field, new LinearLayout.LayoutParams(0, -1, 1));

        TextView suffix = new TextView(this);
        suffix.setText("kcal");
        suffix.setTextColor(palette.muted);
        suffix.setTextSize(14);
        input.addView(suffix);
        add(sheet, input, 55, 13);

        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.END);
        Button cancel = button("Cancel", palette.ink, palette.surfaceColor);
        Button add = button("Add", palette.onAccent, palette.accentColor);
        actions.addView(cancel, new LinearLayout.LayoutParams(dp(96), dp(48)));
        actions.addView(add, new LinearLayout.LayoutParams(dp(106), dp(48)));
        add(sheet, actions, 48, 12);

        dialog.setContentView(sheet);
        dialog.setOnDismissListener(ignored -> finish());
        cancel.setOnClickListener(ignored -> dialog.dismiss());
        add.setOnClickListener(ignored -> {
            Integer amount = Inputs.amount(field, false);
            if (amount == null) return;
            add.setEnabled(false);
            long now = System.currentTimeMillis();
            LogStore.IO.execute(() -> {
                try {
                    LogStore.get(this).add(amount, now, true, "");
                } catch (RuntimeException e) {
                    Log.e("CalorieLog", "Could not save calories", e);
                    runOnUiThread(() -> {
                        add.setEnabled(true);
                        field.setError("Could not save. Try again.");
                    });
                    return;
                }
                runOnUiThread(() -> {
                    Toast.makeText(this, "+" + Widgets.amount(amount) + " kcal logged", Toast.LENGTH_SHORT).show();
                    dialog.dismiss();
                });
                Widgets.refresh(this);
            });
        });
        field.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            if (add.isEnabled()) add.performClick();
            return true;
        });

        Window window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setDimAmount(.34f);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        field.requestFocus();
        dialog.show();
        int available = getResources().getDisplayMetrics().widthPixels - dp(24);
        window.setLayout(Math.min(available, dp(430)), WindowManager.LayoutParams.WRAP_CONTENT);
        inputField = field;
    }

    private EditText inputField;

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (inputField != null) state.putString("amount", inputField.getText().toString());
    }

    private Button button(String label, int ink, int fill) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setText(label);
        button.setTextColor(ink);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setBackground(rounded(fill, 11));
        button.setStateListAnimator(null);
        return button;
    }

    private void add(LinearLayout parent, LinearLayout row, int height, int marginTop) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(height));
        params.topMargin = dp(marginTop);
        parent.addView(row, params);
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(radius));
        return background;
    }

    private int dp(int amount) { return Inputs.dp(this, amount); }
}
