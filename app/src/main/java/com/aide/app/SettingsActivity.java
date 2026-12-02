package com.aide.app;

import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatDelegate;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;

import java.util.ArrayList;
import java.util.List;

public class SettingsActivity extends BaseActivity {
    private TextInputEditText key;
    private TextInputEditText model;
    private TextInputEditText fallback;
    private MaterialAutoCompleteTextView calendar;
    private List<CalendarHelper.Cal> cals = new ArrayList<>();
    private int selected = -1;
    private int briefMin;
    private MaterialSwitch briefSwitch;
    private MaterialSwitch screenSwitch;
    private ChipGroup screenGroup;
    private Button briefTime;
    private Button usageBtn;
    private MaterialSwitch syncSwitch;
    private MaterialSwitch attendAsk;
    private TextInputEditText remind;
    private TextInputEditText about;

    private Button themeBtn;

    private final ActivityResultLauncher<String[]> semesterPick =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::importSemester);

    private final ActivityResultLauncher<String[]> perms =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), r -> loadCalendars());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_settings);
        Ui.insets(findViewById(R.id.root));

        MaterialToolbar tb = findViewById(R.id.toolbar);
        tb.setNavigationOnClickListener(v -> finish());
        key = findViewById(R.id.key);
        model = findViewById(R.id.model);
        fallback = findViewById(R.id.fallback);
        calendar = findViewById(R.id.calendar);

        briefSwitch = findViewById(R.id.sw_brief);
        screenSwitch = findViewById(R.id.sw_screen);
        screenGroup = findViewById(R.id.screen_group);
        briefTime = findViewById(R.id.btn_brief_time);
        usageBtn = findViewById(R.id.btn_usage);
        syncSwitch = findViewById(R.id.sw_sync);
        attendAsk = findViewById(R.id.sw_attend_ask);
        remind = findViewById(R.id.remind);
        about = findViewById(R.id.about);
        syncSwitch.setChecked(Prefs.syncOn(this));
        attendAsk.setChecked(Prefs.attendAsk(this));
        remind.setText(String.valueOf(Prefs.classRemind(this)));
        about.setText(Prefs.aboutMe(this));
        findViewById(R.id.btn_meals).setOnClickListener(v -> startActivity(new Intent(this, MealsActivity.class)));
        findViewById(R.id.btn_semester).setOnClickListener(v -> semesterPick.launch(new String[]{"*/*"}));
        findViewById(R.id.btn_cleanup).setOnClickListener(v -> cleanup());
        themeBtn = findViewById(R.id.btn_theme);
        renderTheme();
        themeBtn.setOnClickListener(v -> pickTheme());

        briefSwitch.setChecked(Prefs.briefOn(this));
        briefMin = Prefs.briefMin(this);
        briefTime.setOnClickListener(v -> pickBrief());
        screenSwitch.setChecked(Prefs.screenOn(this));
        screenSwitch.setOnCheckedChangeListener((v, on) -> usageState());
        int threshold = Prefs.screenMin(this);
        boolean matched = false;
        for (int i = 0; i < screenGroup.getChildCount(); i++) {
            View v = screenGroup.getChildAt(i);
            if (v instanceof Chip && Integer.parseInt(String.valueOf(v.getTag())) == threshold) {
                ((Chip) v).setChecked(true);
                matched = true;
            }
        }
        if (!matched && screenGroup.getChildCount() > 1) ((Chip) screenGroup.getChildAt(1)).setChecked(true);
        usageBtn.setOnClickListener(v -> openUsageAccess());
        renderBrief();

        key.setText(Prefs.apiKey(this));
        model.setText(Prefs.model(this));
        fallback.setText(Prefs.fallbackModel(this));
        calendar.setOnItemClickListener((p, v, pos, rowId) -> selected = pos);
        findViewById(R.id.btn_save).setOnClickListener(v -> save());

        if (CalendarHelper.has(this)) {
            loadCalendars();
        } else {
            perms.launch(CalendarHelper.PERMS);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        usageState();
    }

    private void renderTheme() {
        int m = Prefs.theme(this);
        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        themeBtn.setText("Theme: " + (m == 1 ? "Light" : m == 2 ? "Dark" : "Follow phone") + "  (showing " + (night ? "dark" : "light") + ")");
    }

    private void pickTheme() {
        String[] names = {"Follow phone", "Light", "Dark"};
        new MaterialAlertDialogBuilder(this)
                .setTitle("Theme")
                .setSingleChoiceItems(names, Prefs.theme(this), (d, i) -> {
                    Prefs.setTheme(this, i);
                    d.dismiss();
                    AppCompatDelegate.setDefaultNightMode(Aide.nightMode(i));
                    getDelegate().setLocalNightMode(Aide.nightMode(i));
                    recreate();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void importSemester(Uri uri) {
        if (uri == null) return;
        Context app = getApplicationContext();
        Bg.run(() -> {
            String msg;
            try {
                msg = SemesterImport.apply(app, SemesterImport.read(app, uri));
            } catch (Exception e) {
                msg = "Could not read that file.";
            }
            String shown = msg;
            Bg.main(() -> Toast.makeText(app, shown, Toast.LENGTH_LONG).show());
        });
    }

    private void cleanup() {
        if (!CalendarHelper.has(this)) {
            Toast.makeText(this, "Allow calendar access first.", Toast.LENGTH_LONG).show();
            return;
        }
        Context app = getApplicationContext();
        Bg.run(() -> {
            int n = CalSync.staleCount(app);
            Bg.main(() -> {
                if (isFinishing()) return;
                if (n == 0) {
                    Toast.makeText(app, "No Aide timetable events found in your calendars.", Toast.LENGTH_LONG).show();
                    return;
                }
                new MaterialAlertDialogBuilder(this)
                        .setTitle("Remove " + n + " events?")
                        .setMessage("These are the class and holiday events Aide added to your calendars. Your own events and task reminders are not touched. Today's timetable is added back right after.")
                        .setPositiveButton("Remove", (d, w) -> Bg.run(() -> {
                            int gone = CalSync.removeAll(app);
                            CalSync.run(app);
                            Bg.main(() -> Toast.makeText(app, "Removed " + gone + " events", Toast.LENGTH_LONG).show());
                        }))
                        .setNegativeButton("Cancel", null)
                        .show();
            });
        });
    }

    private void renderBrief() {
        briefTime.setText("Brief at " + Ui.clock(briefMin));
    }

    private void pickBrief() {
        MaterialTimePicker tp = new MaterialTimePicker.Builder()
                .setTimeFormat(TimeFormat.CLOCK_12H)
                .setHour(briefMin / 60)
                .setMinute(briefMin % 60)
                .setTitleText("Morning brief time")
                .build();
        tp.addOnPositiveButtonClickListener(v -> {
            briefMin = tp.getHour() * 60 + tp.getMinute();
            renderBrief();
        });
        tp.show(getSupportFragmentManager(), "brief");
    }

    private void usageState() {
        usageBtn.setVisibility(screenSwitch.isChecked() && !Usage.has(this) ? View.VISIBLE : View.GONE);
    }

    private void openUsageAccess() {
        Intent i = new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).setData(Uri.parse("package:" + getPackageName()));
        try {
            startActivity(i);
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
        }
    }

    private int screenMinutes() {
        for (int i = 0; i < screenGroup.getChildCount(); i++) {
            View v = screenGroup.getChildAt(i);
            if (v instanceof Chip && ((Chip) v).isChecked()) return Integer.parseInt(String.valueOf(v.getTag()));
        }
        return 45;
    }

    private void loadCalendars() {
        cals = CalendarHelper.calendars(this);
        List<String> labels = new ArrayList<>();
        for (CalendarHelper.Cal k : cals) labels.add(k.label);
        calendar.setAdapter(new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, labels));
        long current = CalendarHelper.resolveCalendarId(this);
        selected = -1;
        for (int i = 0; i < cals.size(); i++) {
            if (cals.get(i).id == current) {
                selected = i;
                calendar.setText(labels.get(i), false);
            }
        }
    }

    private void save() {
        String k = key.getText() == null ? "" : key.getText().toString().trim();
        String m = model.getText() == null ? "" : model.getText().toString().trim();
        Prefs.setApiKey(this, k);
        if (!k.isEmpty() && Prefs.apiKey(this).isEmpty()) {
            Toast.makeText(this, "Could not store the key securely on this device.", Toast.LENGTH_LONG).show();
            return;
        }
        Prefs.setModel(this, m);
        Prefs.setFallbackModel(this, fallback.getText() == null ? "" : fallback.getText().toString().trim());
        if (selected >= 0 && selected < cals.size()) Prefs.setCalendarId(this, cals.get(selected).id);
        Prefs.setBrief(this, briefSwitch.isChecked(), briefMin);
        Prefs.setScreen(this, screenSwitch.isChecked(), screenMinutes());
        int rm;
        try {
            rm = Integer.parseInt(remind.getText() == null ? "" : remind.getText().toString().trim());
        } catch (NumberFormatException e) {
            rm = 15;
        }
        Prefs.setClassRemind(this, Math.max(0, Math.min(180, rm)));
        Prefs.setSyncOn(this, syncSwitch.isChecked());
        Prefs.setAttendAsk(this, attendAsk.isChecked());
        Prefs.setAboutMe(this, about.getText() == null ? "" : about.getText().toString());
        Usage.apply(this);
        android.content.Context app = getApplicationContext();
        Bg.run(() -> {
            Agenda.rearm(app);
            CalSync.run(app);
        });
        Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show();
        finish();
    }
}
