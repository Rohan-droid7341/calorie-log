package local.calorielog;

import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputFilter;
import android.widget.EditText;

public final class FavoriteSetup extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        int id = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        Intent result = new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
        setResult(RESULT_CANCELED, result);
        var info = AppWidgetManager.getInstance(this).getAppWidgetInfo(id);
        if (info == null || !new ComponentName(this, Widgets.FavoriteMeal.class).equals(info.provider)) {
            finish();
            return;
        }

        LogStore store = LogStore.get(this);
        LogStore.Favorite favorite = store.favorite(id);
        EditText name = new EditText(this);
        name.setSingleLine();
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(30)});
        name.setHint("Meal name");
        name.setText(favorite.label());
        EditText amount = Inputs.number(this, "Calories", Integer.toString(favorite.amount()));
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Favorite meal")
                .setView(Inputs.wrap(this, name, amount)).setNegativeButton("Cancel", null)
                .setPositiveButton("Save", null).create();
        dialog.setOnDismissListener(ignored -> finish());
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(ignored -> {
            String label = name.getText().toString().trim();
            if (label.isEmpty()) {
                name.setError("Enter a meal name");
                name.requestFocus();
                return;
            }
            Integer kcal = Inputs.amount(amount, false);
            if (kcal == null) return;
            store.setFavorite(id, label, kcal);
            LogStore.IO.execute(() -> Widgets.refresh(getApplicationContext()));
            setResult(RESULT_OK, result);
            dialog.dismiss();
        });
    }
}
