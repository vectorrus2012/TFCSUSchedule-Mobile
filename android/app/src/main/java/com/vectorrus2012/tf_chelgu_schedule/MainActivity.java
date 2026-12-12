package com.vectorrus2012.tf_chelgu_schedule;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.net.Uri;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONException;

import java.text.SimpleDateFormat;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

public class MainActivity extends Activity {
    static final String PREFS = "schedule_preferences_v2";
    private static final int BRAND = Color.rgb(139, 30, 36);
    private static final int BRAND_DARK = Color.rgb(104, 20, 25);
    private static final int NOTIFICATION_PERMISSION_REQUEST = 2202;
    private static final int SNAPSHOT_DOCUMENT_REQUEST = 2205;
    private static final int[] NOTIFICATION_LEADS = {0, 5, 10, 15, 20, 30, 45, 60};
    private final ApiClient api = new ApiClient();
    private SharedPreferences preferences;
    private Models.TargetKind kind = Models.TargetKind.GROUP;
    private Models.Selection selection;
    private List<Models.Selection> selections = new ArrayList<>();
    private Calendar rangeStart;
    private Calendar rangeEnd;
    private List<Models.ScheduleDay> loadedDays = new ArrayList<>();
    private List<Models.ScheduleDay> visibleDays = new ArrayList<>();
    private boolean hidePastDays;

    private Spinner kindSpinner;
    private Button selectionButton;
    private Button rangeStartButton;
    private Button rangeEndButton;
    private TextView weekLabel;
    private TextView metaLabel;
    private TextView emptyLabel;
    private ProgressBar progress;
    private Switch notificationsSwitch;
    private TextView notificationStatusLabel;
    private Button trackedGroupsButton;
    private Button trackedTeachersButton;
    private Button trackedAuditoriumsButton;
    private ScheduleAdapter scheduleAdapter;
    private View snapshotFooter;
    private byte[] pendingSnapshot;
    private String statusText = "Загрузка расписания…";
    private boolean loading;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        preferences = getSharedPreferences(PREFS, MODE_PRIVATE);
        try {
            kind = Models.TargetKind.valueOf(preferences.getString("kind", "GROUP"));
        } catch (Exception ignored) {}
        long savedStart = preferences.getLong("range_start_millis",
                preferences.getLong("week_start_millis", -1L));
        rangeStart = savedStart > 0 ? dayOf(new Date(savedStart)) : mondayOf(new Date());
        long savedEnd = preferences.getLong("range_end_millis", -1L);
        rangeEnd = savedEnd > 0 ? dayOf(new Date(savedEnd)) : addDays(rangeStart, 6);
        if (rangeEnd.before(rangeStart)) rangeEnd = (Calendar) rangeStart.clone();
        hidePastDays = preferences.getBoolean("hide_past_days", false);
        buildInterface();
        loadTargets(false);
        NotificationScheduler.initialize(this);
    }

    @Override protected void onDestroy() {
        api.close();
        super.onDestroy();
    }

    private void buildInterface() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(243, 246, 248));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(18), dp(10), dp(10), dp(10));
        header.setBackgroundColor(BRAND);
        LinearLayout titleColumn = new LinearLayout(this);
        titleColumn.setOrientation(LinearLayout.VERTICAL);
        TextView title = label("Расписание ТФ ЧелГУ", 22, Color.WHITE, true);
        titleColumn.addView(title);
        TextView subtitle = label("Актуальное расписание занятий", 12,
                Color.rgb(242, 207, 209), false);
        LinearLayout.LayoutParams subtitleParams = wrap();
        subtitleParams.topMargin = dp(2);
        titleColumn.addView(subtitle, subtitleParams);
        header.addView(titleColumn, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button settings = compactButton("⚙");
        settings.setTextColor(Color.WHITE);
        settings.setTextSize(22);
        settings.setContentDescription("Настройки расписания");
        header.addView(settings, new LinearLayout.LayoutParams(dp(54), dp(52)));
        root.addView(header, matchWrap());

        FrameLayout content = new FrameLayout(this);
        ListView list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setClipToPadding(false);
        list.setPadding(0, 0, 0, dp(16));
        LinearLayout snapshotFooterLayout = new LinearLayout(this);
        snapshotFooterLayout.setPadding(dp(16), dp(12), dp(16), dp(20));
        Button snapshotButton = new Button(this);
        snapshotButton.setText("📷  Снимок расписания");
        snapshotButton.setAllCaps(false);
        snapshotButton.setTextSize(16);
        snapshotButton.setTextColor(Color.WHITE);
        snapshotButton.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        snapshotButton.setBackground(rounded(BRAND, 12, BRAND));
        snapshotFooterLayout.addView(snapshotButton, match(dp(54)));
        snapshotFooter = snapshotFooterLayout;
        snapshotFooter.setVisibility(View.GONE);
        list.addFooterView(snapshotFooter, null, false);
        scheduleAdapter = new ScheduleAdapter(this);
        list.setAdapter(scheduleAdapter);
        emptyLabel = label("Загрузка расписания…", 15, Color.rgb(96, 105, 111), false);
        emptyLabel.setGravity(Gravity.CENTER);
        emptyLabel.setPadding(dp(30), dp(30), dp(30), dp(30));
        content.addView(emptyLabel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        content.addView(list, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        list.setEmptyView(emptyLabel);
        root.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        applySystemInsets(root, header, list, dp(10), dp(16));
        setContentView(root);
        root.requestApplyInsets();
        getWindow().setStatusBarColor(BRAND_DARK);
        settings.setOnClickListener(v -> showSettingsDialog());
        snapshotButton.setOnClickListener(v -> createScheduleSnapshot());
    }

    private void showSettingsDialog() {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Color.rgb(246, 246, 247));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(18), dp(10), dp(8), dp(10));
        top.setBackgroundColor(BRAND);
        TextView heading = label("Настройки", 22, Color.WHITE, true);
        top.addView(heading, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button close = compactButton("×");
        close.setTextColor(Color.WHITE);
        close.setContentDescription("Закрыть настройки");
        top.addView(close, new LinearLayout.LayoutParams(dp(52), dp(50)));
        page.addView(top, matchWrap());

        ScrollView scroll = new ScrollView(this);
        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.VERTICAL);
        controls.setPadding(dp(16), dp(14), dp(16), dp(24));

        controls.addView(sectionLabel("Вид расписания"), matchWrap());
        kindSpinner = new Spinner(this);
        ArrayAdapter<Models.TargetKind> kindAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, Models.TargetKind.values());
        kindAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        kindSpinner.setAdapter(kindAdapter);
        kindSpinner.setSelection(kind.ordinal(), false);
        kindSpinner.setBackground(rounded(Color.WHITE, 12, Color.rgb(220, 220, 224)));
        controls.addView(kindSpinner, match(dp(54)));

        controls.addView(sectionLabel("Выбор"), sectionParams());
        selectionButton = new Button(this);
        selectionButton.setAllCaps(false);
        selectionButton.setTextSize(16);
        selectionButton.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        selectionButton.setPadding(dp(16), dp(10), dp(12), dp(10));
        selectionButton.setMinHeight(dp(66));
        selectionButton.setMaxLines(4);
        selectionButton.setEllipsize(TextUtils.TruncateAt.END);
        selectionButton.setTextColor(Color.rgb(35, 38, 41));
        selectionButton.setBackground(rounded(Color.WHITE, 12, Color.rgb(220, 220, 224)));
        controls.addView(selectionButton, matchWrap());

        controls.addView(sectionLabel("Период"), sectionParams());
        LinearLayout datesRow = new LinearLayout(this);
        datesRow.setOrientation(LinearLayout.HORIZONTAL);
        rangeStartButton = outlineButton("");
        rangeEndButton = outlineButton("");
        datesRow.addView(rangeStartButton, new LinearLayout.LayoutParams(
                0, dp(52), 1));
        LinearLayout.LayoutParams endDateParams = new LinearLayout.LayoutParams(
                0, dp(52), 1);
        endDateParams.leftMargin = dp(8);
        datesRow.addView(rangeEndButton, endDateParams);
        controls.addView(datesRow, match(dp(52)));
        LinearLayout weekRow = new LinearLayout(this);
        weekRow.setGravity(Gravity.CENTER_VERTICAL);
        weekRow.setBackground(rounded(Color.WHITE, 12, Color.rgb(220, 220, 224)));
        Button previous = compactButton("‹");
        Button next = compactButton("›");
        weekLabel = label("", 16, Color.rgb(31, 38, 42), true);
        weekLabel.setGravity(Gravity.CENTER);
        weekRow.addView(previous, new LinearLayout.LayoutParams(dp(52), dp(54)));
        weekRow.addView(weekLabel, new LinearLayout.LayoutParams(0, dp(54), 1));
        weekRow.addView(next, new LinearLayout.LayoutParams(dp(52), dp(54)));
        LinearLayout.LayoutParams weekParams = match(dp(54));
        weekParams.topMargin = dp(8);
        controls.addView(weekRow, weekParams);
        Button currentWeek = outlineButton("Перейти к текущей неделе");
        LinearLayout.LayoutParams currentParams = match(dp(48));
        currentParams.topMargin = dp(8);
        controls.addView(currentWeek, currentParams);
        Switch hidePastSwitch = new Switch(this);
        hidePastSwitch.setText("Скрывать прошедшие дни");
        hidePastSwitch.setTextSize(15);
        hidePastSwitch.setTextColor(Color.rgb(35, 38, 41));
        hidePastSwitch.setChecked(hidePastDays);
        LinearLayout.LayoutParams hidePastParams = match(dp(52));
        hidePastParams.topMargin = dp(6);
        controls.addView(hidePastSwitch, hidePastParams);

        controls.addView(sectionLabel("Обновление"), sectionParams());
        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        statusRow.setPadding(dp(14), dp(12), dp(10), dp(12));
        statusRow.setBackground(rounded(Color.WHITE, 12, Color.rgb(220, 220, 224)));
        metaLabel = label(statusText, 14, Color.rgb(88, 94, 99), false);
        statusRow.addView(metaLabel, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleSmall);
        progress.setVisibility(loading ? View.VISIBLE : View.GONE);
        statusRow.addView(progress, new LinearLayout.LayoutParams(dp(34), dp(34)));
        controls.addView(statusRow, matchWrap());
        Button refresh = new Button(this);
        refresh.setText("↻  Обновить расписание");
        refresh.setAllCaps(false);
        refresh.setTextSize(16);
        refresh.setTextColor(Color.WHITE);
        refresh.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        refresh.setBackground(rounded(BRAND, 12, BRAND));
        LinearLayout.LayoutParams refreshParams = match(dp(52));
        refreshParams.topMargin = dp(8);
        controls.addView(refresh, refreshParams);

        controls.addView(sectionLabel("Уведомления о парах"), sectionParams());
        LinearLayout notificationCard = new LinearLayout(this);
        notificationCard.setOrientation(LinearLayout.VERTICAL);
        notificationCard.setPadding(dp(14), dp(10), dp(14), dp(12));
        notificationCard.setBackground(rounded(Color.WHITE, 12, Color.rgb(220, 220, 224)));

        notificationsSwitch = new Switch(this);
        notificationsSwitch.setText("Уведомлять перед началом");
        notificationsSwitch.setTextSize(15);
        notificationsSwitch.setTextColor(Color.rgb(35, 38, 41));
        notificationsSwitch.setChecked(preferences.getBoolean(
                NotificationScheduler.KEY_ENABLED, false));
        notificationCard.addView(notificationsSwitch, match(dp(48)));

        TextView leadHint = label(
                "Время задаётся отдельно для каждой выбранной группы, преподавателя или аудитории.",
                13, Color.rgb(88, 94, 99), false);
        leadHint.setPadding(dp(4), dp(3), dp(4), dp(8));
        notificationCard.addView(leadHint, matchWrap());

        trackedGroupsButton = trackingButton();
        trackedTeachersButton = trackingButton();
        trackedAuditoriumsButton = trackingButton();
        notificationCard.addView(trackedGroupsButton, trackingButtonParams());
        notificationCard.addView(trackedTeachersButton, trackingButtonParams());
        notificationCard.addView(trackedAuditoriumsButton, trackingButtonParams());

        notificationStatusLabel = label(NotificationScheduler.currentStatus(this), 12,
                Color.rgb(88, 94, 99), false);
        notificationStatusLabel.setPadding(dp(4), dp(10), dp(4), 0);
        notificationCard.addView(notificationStatusLabel, matchWrap());
        controls.addView(notificationCard, matchWrap());

        TextView source = label("Источник: tfcsu.ru:8100", 12,
                Color.rgb(120, 124, 128), false);
        LinearLayout.LayoutParams sourceParams = matchWrap();
        sourceParams.topMargin = dp(22);
        controls.addView(source, sourceParams);

        scroll.addView(controls, matchWrap());
        page.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        applySystemInsets(page, top, scroll, dp(10), 0);
        dialog.setContentView(page);

        kindSpinner.setOnItemSelectedListener(new SimpleItemSelectedListener(position -> {
            Models.TargetKind newKind = Models.TargetKind.values()[position];
            if (newKind == kind && !selections.isEmpty()) return;
            kind = newKind;
            selection = null;
            selections = new ArrayList<>();
            loadedDays = new ArrayList<>();
            visibleDays = new ArrayList<>();
            setSnapshotFooterVisible(false);
            preferences.edit().putString("kind", kind.name()).apply();
            updateSelectionButton();
            scheduleAdapter.setData(new ArrayList<>(), kind);
            loadTargets(false);
        }));
        selectionButton.setOnClickListener(v -> showSelectionDialog());
        previous.setOnClickListener(v -> moveWeek(-7));
        next.setOnClickListener(v -> moveWeek(7));
        rangeStartButton.setOnClickListener(v -> showDatePicker(rangeStart, selectedDate -> {
            rangeStart = selectedDate;
            if (rangeEnd.before(rangeStart)) rangeEnd = (Calendar) rangeStart.clone();
            saveRange();
            updateRangeButtons(rangeStartButton, rangeEndButton);
            updateWeekLabel();
            loadSchedule(false);
        }));
        rangeEndButton.setOnClickListener(v -> showDatePicker(rangeEnd, selectedDate -> {
            rangeEnd = selectedDate.before(rangeStart)
                    ? (Calendar) rangeStart.clone() : selectedDate;
            saveRange();
            updateRangeButtons(rangeStartButton, rangeEndButton);
            updateWeekLabel();
            loadSchedule(false);
        }));
        currentWeek.setOnClickListener(v -> {
            rangeStart = mondayOf(new Date());
            rangeEnd = addDays(rangeStart, 6);
            saveRange();
            updateRangeButtons(rangeStartButton, rangeEndButton);
            updateWeekLabel();
            loadSchedule(false);
        });
        hidePastSwitch.setOnCheckedChangeListener((button, checked) -> {
            hidePastDays = checked;
            preferences.edit().putBoolean("hide_past_days", checked).apply();
            applyDayVisibility();
        });
        refresh.setOnClickListener(v -> {
            if (selection == null) loadTargets(true); else loadSchedule(true);
            refreshNotifications();
        });
        notificationsSwitch.setOnCheckedChangeListener((button, checked) -> {
            preferences.edit().putBoolean(NotificationScheduler.KEY_ENABLED, checked).apply();
            if (checked) ensureNotificationPermissionAndRefresh();
            else {
                NotificationScheduler.disable(this);
                updateNotificationStatus();
            }
        });
        trackedGroupsButton.setOnClickListener(v -> showTrackingDialog(Models.TargetKind.GROUP));
        trackedTeachersButton.setOnClickListener(v -> showTrackingDialog(Models.TargetKind.TEACHER));
        trackedAuditoriumsButton.setOnClickListener(
                v -> showTrackingDialog(Models.TargetKind.AUDITORIUM));
        close.setOnClickListener(v -> dialog.dismiss());

        updateSelectionButton();
        updateRangeButtons(rangeStartButton, rangeEndButton);
        updateWeekLabel();
        updateTrackingButtons();
        dialog.setOnDismissListener(ignored -> {
            kindSpinner = null;
            selectionButton = null;
            rangeStartButton = null;
            rangeEndButton = null;
            weekLabel = null;
            metaLabel = null;
            progress = null;
            notificationsSwitch = null;
            notificationStatusLabel = null;
            trackedGroupsButton = null;
            trackedTeachersButton = null;
            trackedAuditoriumsButton = null;
        });
        dialog.show();
        page.requestApplyInsets();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            window.setStatusBarColor(BRAND_DARK);
            window.setNavigationBarColor(Color.WHITE);
        }
    }

    private void loadTargets(boolean force) {
        setLoading(true);
        String cacheKey = "list_cache_" + kind.name();
        String cached = preferences.getString(cacheKey, "");
        if (!cached.isEmpty() && !force) applyTargets(cached, true);
        api.get(kind.listPath, new ApiClient.Callback() {
            @Override public void onSuccess(String json) {
                preferences.edit().putString(cacheKey, json).apply();
                applyTargets(json, false);
            }
            @Override public void onError(String message) {
                setLoading(false);
                if (selections.isEmpty()) {
                    setStatus("Не удалось загрузить список: " + message);
                } else {
                    setStatus("Офлайн · используется сохранённый список");
                }
            }
        });
    }

    private void applyTargets(String json, boolean cached) {
        try {
            List<Models.Selection> parsed = Models.parseSelections(kind, json);
            if (parsed.isEmpty()) throw new JSONException("Список пуст");
            selections = parsed;
            int savedId = preferences.getInt("selected_" + kind.name(), -1);
            Models.Selection chosen = findById(savedId);
            if (chosen == null) chosen = firstUseful(parsed);
            if (selection == null || findById(selection.id) == null) selection = chosen;
            else selection = findById(selection.id);
            updateSelectionButton();
            if (selection != null) loadSchedule(false);
            else setLoading(false);
            if (cached) setStatus("Сохранённые данные · проверяем обновления…");
        } catch (Exception exception) {
            setLoading(false);
            setStatus("Ошибка формата списка: " + exception.getMessage());
        }
    }

    private Models.Selection firstUseful(List<Models.Selection> values) {
        for (Models.Selection value : values) {
            if (kind == Models.TargetKind.TEACHER && "-".equals(value.title.trim())) continue;
            if (kind == Models.TargetKind.AUDITORIUM && value.title.contains("не указана")) continue;
            return value;
        }
        return values.isEmpty() ? null : values.get(0);
    }

    private Models.Selection findById(int id) {
        for (Models.Selection item : selections) if (item.id == id) return item;
        return null;
    }

    private void loadSchedule(boolean force) {
        if (selection == null) return;
        setLoading(true);
        String from = apiDate(rangeStart.getTime());
        String to = apiDate(rangeEnd.getTime());
        String cacheKey = "schedule_" + kind.name() + "_" + selection.id + "_"
                + from + "_" + to;
        String cached = preferences.getString(cacheKey, "");
        if (!cached.isEmpty() && !force) applySchedule(cached, true);

        String path = kind.schedulePath + "?" + kind.idParameter + "=" + selection.id
                + "&date_from=" + encode(from) + "&date_to=" + encode(to);
        api.get(path, new ApiClient.Callback() {
            @Override public void onSuccess(String json) {
                preferences.edit().putString(cacheKey, json).apply();
                applySchedule(json, false);
            }
            @Override public void onError(String message) {
                setLoading(false);
                if (!cached.isEmpty()) {
                    setStatus("Офлайн · показаны последние сохранённые данные");
                    if (force) {
                        applySchedule(cached, true);
                        setLoading(false);
                    }
                } else {
                    loadedDays = new ArrayList<>();
                    visibleDays = new ArrayList<>();
                    setSnapshotFooterVisible(false);
                    scheduleAdapter.setData(new ArrayList<>(), kind);
                    setStatus("Не удалось загрузить расписание: " + message);
                }
            }
        });
    }

    private void applySchedule(String json, boolean cached) {
        try {
            Models.ScheduleResult result = Models.parseSchedule(json);
            loadedDays = new ArrayList<>(result.days);
            applyDayVisibility();
            String status = cached ? "Сохранённые данные" : "Обновлено сейчас";
            if (!result.updatedAt.isEmpty()) status += " · расписание изменено " + result.updatedAt;
            setStatus(status);
            setLoading(cached);
        } catch (Exception exception) {
            setLoading(false);
            setStatus("Ошибка формата расписания: " + exception.getMessage());
        }
    }

    private void ensureNotificationPermissionAndRefresh() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    NOTIFICATION_PERMISSION_REQUEST);
            return;
        }
        NotificationScheduler.schedulePeriodicRefresh(this);
        refreshNotifications();
    }

    private void refreshNotifications() {
        if (!preferences.getBoolean(NotificationScheduler.KEY_ENABLED, false)) return;
        if (notificationStatusLabel != null) {
            notificationStatusLabel.setText("Обновляем уведомления…");
        }
        NotificationScheduler.refresh(this, this::updateNotificationStatus);
    }

    private void updateNotificationStatus() {
        runOnUiThread(() -> {
            if (notificationStatusLabel != null) {
                notificationStatusLabel.setText(NotificationScheduler.currentStatus(this));
            }
        });
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                                      int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != NOTIFICATION_PERMISSION_REQUEST) return;
        boolean granted = grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (granted) {
            NotificationScheduler.schedulePeriodicRefresh(this);
            refreshNotifications();
        } else {
            preferences.edit()
                    .putBoolean(NotificationScheduler.KEY_ENABLED, false)
                    .putString(NotificationScheduler.KEY_STATUS,
                            "Уведомления запрещены в настройках системы")
                    .apply();
            if (notificationsSwitch != null) notificationsSwitch.setChecked(false);
            updateNotificationStatus();
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != SNAPSHOT_DOCUMENT_REQUEST) return;
        byte[] image = pendingSnapshot;
        pendingSnapshot = null;
        if (resultCode != RESULT_OK || data == null || data.getData() == null || image == null) {
            return;
        }
        Uri destination = data.getData();
        try (OutputStream output = getContentResolver().openOutputStream(destination)) {
            if (output == null) throw new IllegalStateException("Файл недоступен");
            output.write(image);
            output.flush();
            Toast.makeText(this, "Снимок расписания сохранён", Toast.LENGTH_SHORT).show();
        } catch (Exception exception) {
            Toast.makeText(this, "Не удалось сохранить снимок", Toast.LENGTH_LONG).show();
        }
    }

    private void showTrackingDialog(Models.TargetKind trackingKind) {
        String cacheKey = "list_cache_" + trackingKind.name();
        String cached = preferences.getString(cacheKey, "");
        if (!cached.isEmpty()) {
            try {
                List<Models.Selection> values = Models.parseSelections(trackingKind, cached);
                if (!values.isEmpty()) {
                    showTrackingSelectionDialog(trackingKind, values);
                    return;
                }
            } catch (Exception ignored) {}
        }

        Toast.makeText(this, "Загружаем список…", Toast.LENGTH_SHORT).show();
        api.get(trackingKind.listPath, new ApiClient.Callback() {
            @Override public void onSuccess(String json) {
                try {
                    List<Models.Selection> values = Models.parseSelections(trackingKind, json);
                    preferences.edit().putString(cacheKey, json).apply();
                    showTrackingSelectionDialog(trackingKind, values);
                } catch (Exception exception) {
                    Toast.makeText(MainActivity.this, "Не удалось прочитать список",
                            Toast.LENGTH_SHORT).show();
                }
            }

            @Override public void onError(String message) {
                Toast.makeText(MainActivity.this, "Не удалось загрузить список: " + message,
                        Toast.LENGTH_LONG).show();
            }
        });
    }

    private void showTrackingSelectionDialog(Models.TargetKind trackingKind,
                                             List<Models.Selection> values) {
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        container.setPadding(pad, dp(6), pad, 0);
        EditText search = new EditText(this);
        search.setSingleLine(true);
        search.setHint("Поиск");
        search.setTextSize(16);
        container.addView(search, match(dp(52)));
        ListView list = new ListView(this);
        Set<Integer> selectedIDs = new HashSet<>();
        Map<Integer, Integer> leadMinutesByID = new HashMap<>();
        for (TrackingStore.TrackedTarget target
                : TrackingStore.loadTargets(preferences, trackingKind)) {
            selectedIDs.add(target.selection.id);
            leadMinutesByID.put(target.selection.id, target.leadMinutes);
        }
        int defaultLead = preferences.getInt(NotificationScheduler.KEY_LEAD_MINUTES, 10);
        TrackingListAdapter adapter = new TrackingListAdapter(this, values, selectedIDs,
                leadMinutesByID, defaultLead);
        list.setAdapter(adapter);
        container.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(440)));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(trackingDialogTitle(trackingKind))
                .setView(container)
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Готово", (ignored, which) -> {
                    TrackingStore.saveTargets(preferences, trackingKind,
                            adapter.selectedTargets(trackingKind));
                    updateTrackingButtons();
                    if (preferences.getBoolean(NotificationScheduler.KEY_ENABLED, false)) {
                        ensureNotificationPermissionAndRefresh();
                    }
                })
                .create();
        list.setOnItemClickListener((parent, view, position, id) -> adapter.toggle(position));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                adapter.filter(s.toString());
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        dialog.show();
    }

    private String trackingDialogTitle(Models.TargetKind trackingKind) {
        switch (trackingKind) {
            case GROUP: return "Отслеживаемые группы";
            case TEACHER: return "Отслеживаемые преподаватели";
            default: return "Отслеживаемые аудитории";
        }
    }

    private void updateTrackingButtons() {
        updateTrackingButton(trackedGroupsButton, Models.TargetKind.GROUP, "Группы");
        updateTrackingButton(trackedTeachersButton, Models.TargetKind.TEACHER, "Преподаватели");
        updateTrackingButton(trackedAuditoriumsButton, Models.TargetKind.AUDITORIUM, "Аудитории");
    }

    private void updateTrackingButton(Button button, Models.TargetKind trackingKind, String title) {
        if (button == null) return;
        List<TrackingStore.TrackedTarget> tracked =
                TrackingStore.loadTargets(preferences, trackingKind);
        String summary;
        if (tracked.isEmpty()) {
            summary = "не выбрано";
        } else if (tracked.size() <= 2) {
            List<String> names = new ArrayList<>();
            for (TrackingStore.TrackedTarget target : tracked) {
                String lead = target.leadMinutes == 0 ? "при начале"
                        : "за " + target.leadMinutes + " мин.";
                names.add(target.selection.title + " — " + lead);
            }
            summary = Models.join(", ", names.toArray(new String[0]));
        } else {
            summary = "выбрано: " + tracked.size();
        }
        button.setText(title + ":\n" + summary);
    }

    private void showSelectionDialog() {
        if (selections.isEmpty()) {
            Toast.makeText(this, "Список ещё загружается", Toast.LENGTH_SHORT).show();
            return;
        }
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        container.setPadding(pad, dp(6), pad, 0);
        EditText search = new EditText(this);
        search.setSingleLine(true);
        search.setHint("Поиск");
        search.setTextSize(16);
        container.addView(search, match(dp(52)));
        ListView list = new ListView(this);
        SelectionListAdapter adapter = new SelectionListAdapter(this, selections);
        list.setAdapter(adapter);
        container.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(430)));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Выберите: " + kind.label.toLowerCase(new Locale("ru")))
                .setView(container)
                .setNegativeButton("Закрыть", null)
                .create();
        list.setOnItemClickListener((parent, view, position, id) -> {
            selection = adapter.getSelection(position);
            preferences.edit().putInt("selected_" + kind.name(), selection.id).apply();
            updateSelectionButton();
            dialog.dismiss();
            loadSchedule(false);
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                adapter.filter(s.toString());
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        dialog.setOnShowListener(ignored -> {
            search.requestFocus();
            dialog.getWindow().setSoftInputMode(
                    android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        });
        dialog.show();
    }

    private void updateSelectionButton() {
        if (selectionButton == null) return;
        if (selection == null) {
            selectionButton.setText("Выберите: " + kind.label.toLowerCase(new Locale("ru")));
            return;
        }
        String value = selection.title;
        if (!selection.subtitle.isEmpty()) value += "\n" + selection.subtitle;
        selectionButton.setText(value);
    }

    private void moveWeek(int days) {
        rangeStart.add(Calendar.DAY_OF_MONTH, days);
        rangeEnd.add(Calendar.DAY_OF_MONTH, days);
        saveRange();
        updateRangeButtons(rangeStartButton, rangeEndButton);
        updateWeekLabel();
        loadSchedule(false);
    }

    private void updateWeekLabel() {
        SimpleDateFormat dayMonth = new SimpleDateFormat("d MMM", new Locale("ru"));
        dayMonth.setTimeZone(TimeZone.getTimeZone("Asia/Yekaterinburg"));
        String value = dayMonth.format(rangeStart.getTime()) + " — "
                + dayMonth.format(rangeEnd.getTime());
        if (weekLabel != null) weekLabel.setText(value);
    }

    private void updateRangeButtons(Button startButton, Button endButton) {
        SimpleDateFormat formatter = new SimpleDateFormat("d MMM yyyy", new Locale("ru"));
        formatter.setTimeZone(TimeZone.getTimeZone("Asia/Yekaterinburg"));
        if (startButton != null) {
            startButton.setText("С: " + formatter.format(rangeStart.getTime()));
        }
        if (endButton != null) {
            endButton.setText("По: " + formatter.format(rangeEnd.getTime()));
        }
    }

    private void showDatePicker(Calendar initial, CalendarConsumer consumer) {
        DatePickerDialog picker = new DatePickerDialog(this, (view, year, month, day) -> {
            Calendar selected = Calendar.getInstance(TimeZone.getTimeZone("Asia/Yekaterinburg"));
            selected.clear();
            selected.set(year, month, day, 12, 0, 0);
            consumer.accept(selected);
        }, initial.get(Calendar.YEAR), initial.get(Calendar.MONTH),
                initial.get(Calendar.DAY_OF_MONTH));
        picker.show();
    }

    private void saveRange() {
        preferences.edit()
                .putLong("range_start_millis", rangeStart.getTimeInMillis())
                .putLong("range_end_millis", rangeEnd.getTimeInMillis())
                .putLong("week_start_millis", rangeStart.getTimeInMillis())
                .apply();
    }

    private void applyDayVisibility() {
        if (scheduleAdapter == null) return;
        List<Models.ScheduleDay> visible = new ArrayList<>();
        String today = apiDate(new Date());
        for (Models.ScheduleDay day : loadedDays) {
            if (!hidePastDays || day.date.compareTo(today) >= 0) visible.add(day);
        }
        visibleDays = visible;
        scheduleAdapter.setData(visible, kind);
        setSnapshotFooterVisible(!visible.isEmpty());
    }

    private void setSnapshotFooterVisible(boolean visible) {
        if (snapshotFooter != null) {
            snapshotFooter.setVisibility(visible ? View.VISIBLE : View.GONE);
        }
    }

    private void createScheduleSnapshot() {
        if (visibleDays.isEmpty()) return;
        String title = selection == null ? kind.label : selection.title;
        String subtitle = selection == null ? "" : selection.subtitle;
        byte[] image = ScheduleSnapshotRenderer.render(
                this, title, subtitle, periodText(), visibleDays, kind);
        if (image == null) {
            Toast.makeText(this,
                    "Не удалось создать снимок. Попробуйте сократить период.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        pendingSnapshot = image;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/png");
        SimpleDateFormat nameFormat = new SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US);
        nameFormat.setTimeZone(TimeZone.getTimeZone("Asia/Yekaterinburg"));
        intent.putExtra(Intent.EXTRA_TITLE,
                "Расписание_" + nameFormat.format(new Date()) + ".png");
        try {
            startActivityForResult(intent, SNAPSHOT_DOCUMENT_REQUEST);
        } catch (Exception exception) {
            pendingSnapshot = null;
            Toast.makeText(this, "Не найдено приложение для сохранения файла",
                    Toast.LENGTH_LONG).show();
        }
    }

    private String periodText() {
        SimpleDateFormat formatter = new SimpleDateFormat("d MMM yyyy", new Locale("ru"));
        formatter.setTimeZone(TimeZone.getTimeZone("Asia/Yekaterinburg"));
        return formatter.format(rangeStart.getTime()) + " — "
                + formatter.format(rangeEnd.getTime());
    }

    private void setLoading(boolean loading) {
        this.loading = loading;
        if (progress != null) progress.setVisibility(loading ? View.VISIBLE : View.GONE);
        if (loading && scheduleAdapter != null && scheduleAdapter.getCount() == 0 && emptyLabel != null) {
            emptyLabel.setText("Загрузка расписания…");
        }
    }

    private void setStatus(String status) {
        statusText = status;
        if (metaLabel != null) metaLabel.setText(status);
        if (emptyLabel != null && scheduleAdapter != null && scheduleAdapter.getCount() == 0) {
            emptyLabel.setText(status);
        }
    }

    private static Calendar mondayOf(Date date) {
        Calendar calendar = dayOf(date);
        calendar.setTime(date);
        int day = calendar.get(Calendar.DAY_OF_WEEK);
        int delta = day == Calendar.SUNDAY ? -6 : Calendar.MONDAY - day;
        calendar.add(Calendar.DAY_OF_MONTH, delta);
        calendar.set(Calendar.HOUR_OF_DAY, 12);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        return calendar;
    }

    private static Calendar dayOf(Date date) {
        Calendar calendar = Calendar.getInstance(TimeZone.getTimeZone("Asia/Yekaterinburg"));
        calendar.setTime(date);
        calendar.set(Calendar.HOUR_OF_DAY, 12);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        return calendar;
    }

    private static Calendar addDays(Calendar source, int days) {
        Calendar value = (Calendar) source.clone();
        value.add(Calendar.DAY_OF_MONTH, days);
        return value;
    }

    private static String apiDate(Date date) {
        SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        formatter.setTimeZone(TimeZone.getTimeZone("Asia/Yekaterinburg"));
        return formatter.format(date);
    }

    private static String encode(String value) {
        // API dates contain only ASCII digits and hyphens.
        return value;
    }

    private Button compactButton(String text) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextSize(25);
        button.setTextColor(BRAND);
        button.setAllCaps(false);
        button.setPadding(0, 0, 0, dp(3));
        button.setBackgroundColor(Color.TRANSPARENT);
        return button;
    }

    private Button outlineButton(String text) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextSize(14);
        button.setTextColor(BRAND);
        button.setAllCaps(false);
        button.setBackground(rounded(Color.TRANSPARENT, 12, Color.rgb(205, 182, 184)));
        return button;
    }

    private Button trackingButton() {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setTextSize(14);
        button.setTextColor(Color.rgb(35, 38, 41));
        button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        button.setPadding(dp(12), dp(9), dp(8), dp(9));
        button.setMinHeight(dp(62));
        button.setMaxLines(5);
        button.setEllipsize(TextUtils.TruncateAt.END);
        button.setBackground(rounded(Color.rgb(250, 247, 247), 10,
                Color.rgb(226, 211, 212)));
        return button;
    }

    private LinearLayout.LayoutParams trackingButtonParams() {
        LinearLayout.LayoutParams params = matchWrap();
        params.topMargin = dp(7);
        return params;
    }

    private int indexOfLead(int value) {
        for (int i = 0; i < NOTIFICATION_LEADS.length; i++) {
            if (NOTIFICATION_LEADS[i] == value) return i;
        }
        return 2;
    }

    private TextView sectionLabel(String text) {
        TextView view = label(text, 13, BRAND, true);
        view.setAllCaps(true);
        view.setLetterSpacing(0.04f);
        view.setPadding(dp(4), 0, 0, dp(7));
        return view;
    }

    private LinearLayout.LayoutParams sectionParams() {
        LinearLayout.LayoutParams params = matchWrap();
        params.topMargin = dp(20);
        return params;
    }

    private TextView label(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private GradientDrawable rounded(int fill, int radius, int stroke) {
        GradientDrawable value = new GradientDrawable();
        value.setColor(fill);
        value.setCornerRadius(dp(radius));
        value.setStroke(dp(1), stroke);
        return value;
    }

    private LinearLayout.LayoutParams match(int height) {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height);
    }
    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }
    private LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }
    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @SuppressWarnings("deprecation")
    private void applySystemInsets(View root, View topBar, View bottomView,
                                   int baseTopPadding, int baseBottomPadding) {
        final int topLeft = topBar.getPaddingLeft();
        final int topRight = topBar.getPaddingRight();
        final int topBottom = topBar.getPaddingBottom();
        final int bottomLeft = bottomView.getPaddingLeft();
        final int bottomTop = bottomView.getPaddingTop();
        final int bottomRight = bottomView.getPaddingRight();
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            int statusBar = insets.getSystemWindowInsetTop();
            int navigationBar = insets.getSystemWindowInsetBottom();
            topBar.setPadding(topLeft, baseTopPadding + statusBar, topRight, topBottom);
            bottomView.setPadding(bottomLeft, bottomTop, bottomRight,
                    baseBottomPadding + navigationBar);
            return insets;
        });
    }

    private interface PositionConsumer { void accept(int position); }
    private interface CalendarConsumer { void accept(Calendar value); }
    private static final class SimpleItemSelectedListener
            implements android.widget.AdapterView.OnItemSelectedListener {
        private final PositionConsumer consumer;
        SimpleItemSelectedListener(PositionConsumer consumer) { this.consumer = consumer; }
        @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view,
                                             int position, long id) { consumer.accept(position); }
        @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
    }

    private static final class SelectionListAdapter extends BaseAdapter {
        private final Context context;
        private final List<Models.Selection> source;
        private final List<Models.Selection> visible = new ArrayList<>();
        SelectionListAdapter(Context context, List<Models.Selection> source) {
            this.context = context;
            this.source = source;
            visible.addAll(source);
        }
        void filter(String query) {
            visible.clear();
            String normalized = query.trim().toLowerCase(new Locale("ru"));
            for (Models.Selection item : source) {
                if (normalized.isEmpty() || item.searchableText().contains(normalized)) visible.add(item);
            }
            notifyDataSetChanged();
        }
        Models.Selection getSelection(int position) { return visible.get(position); }
        @Override public int getCount() { return visible.size(); }
        @Override public Object getItem(int position) { return visible.get(position); }
        @Override public long getItemId(int position) { return visible.get(position).id; }
        @Override public View getView(int position, View convertView, ViewGroup parent) {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(8, 18, 8, 18);
            Models.Selection item = visible.get(position);
            TextView title = new TextView(context);
            title.setText(item.title);
            title.setTextSize(16);
            title.setTextColor(Color.rgb(25, 40, 48));
            row.addView(title);
            if (!item.subtitle.isEmpty()) {
                TextView subtitle = new TextView(context);
                subtitle.setText(item.subtitle);
                subtitle.setTextSize(13);
                subtitle.setTextColor(Color.rgb(94, 108, 116));
                row.addView(subtitle);
            }
            return row;
        }
    }

    private static final class TrackingListAdapter extends BaseAdapter {
        private final Context context;
        private final List<Models.Selection> source;
        private final List<Models.Selection> visible = new ArrayList<>();
        private final Set<Integer> selectedIDs;
        private final Map<Integer, Integer> leadMinutesByID;
        private final int defaultLead;

        TrackingListAdapter(Context context, List<Models.Selection> source,
                            Set<Integer> selectedIDs,
                            Map<Integer, Integer> leadMinutesByID,
                            int defaultLead) {
            this.context = context;
            this.source = source;
            this.selectedIDs = new HashSet<>(selectedIDs);
            this.leadMinutesByID = new HashMap<>(leadMinutesByID);
            this.defaultLead = defaultLead;
            visible.addAll(source);
        }

        void filter(String query) {
            visible.clear();
            String normalized = query.trim().toLowerCase(new Locale("ru"));
            for (Models.Selection item : source) {
                if (normalized.isEmpty() || item.searchableText().contains(normalized)) {
                    visible.add(item);
                }
            }
            notifyDataSetChanged();
        }

        void toggle(int position) {
            Models.Selection item = visible.get(position);
            if (selectedIDs.contains(item.id)) selectedIDs.remove(item.id);
            else {
                selectedIDs.add(item.id);
                if (!leadMinutesByID.containsKey(item.id)) {
                    leadMinutesByID.put(item.id, defaultLead);
                }
            }
            notifyDataSetChanged();
        }

        List<TrackingStore.TrackedTarget> selectedTargets(Models.TargetKind kind) {
            List<TrackingStore.TrackedTarget> result = new ArrayList<>();
            for (Models.Selection item : source) {
                if (selectedIDs.contains(item.id)) {
                    int lead = leadMinutesByID.containsKey(item.id)
                            ? leadMinutesByID.get(item.id) : defaultLead;
                    result.add(new TrackingStore.TrackedTarget(kind, item, lead));
                }
            }
            return result;
        }

        @Override public int getCount() { return visible.size(); }
        @Override public Object getItem(int position) { return visible.get(position); }
        @Override public long getItemId(int position) { return visible.get(position).id; }

        @Override public View getView(int position, View convertView, ViewGroup parent) {
            int pad = Math.round(12 * context.getResources().getDisplayMetrics().density);
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, pad, 0, pad);
            Models.Selection item = visible.get(position);

            LinearLayout mainRow = new LinearLayout(context);
            mainRow.setOrientation(LinearLayout.HORIZONTAL);
            mainRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout text = new LinearLayout(context);
            text.setOrientation(LinearLayout.VERTICAL);
            TextView title = new TextView(context);
            title.setText(item.title);
            title.setTextSize(16);
            title.setTextColor(Color.rgb(25, 40, 48));
            text.addView(title);
            if (!item.subtitle.isEmpty()) {
                TextView subtitle = new TextView(context);
                subtitle.setText(item.subtitle);
                subtitle.setTextSize(13);
                subtitle.setTextColor(Color.rgb(94, 108, 116));
                text.addView(subtitle);
            }
            mainRow.addView(text, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1));

            CheckBox check = new CheckBox(context);
            check.setChecked(selectedIDs.contains(item.id));
            check.setClickable(false);
            check.setFocusable(false);
            mainRow.addView(check);
            row.addView(mainRow, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            if (selectedIDs.contains(item.id)) {
                LinearLayout leadRow = new LinearLayout(context);
                leadRow.setGravity(Gravity.CENTER_VERTICAL);
                TextView label = new TextView(context);
                label.setText("Напомнить");
                label.setTextSize(13);
                label.setTextColor(Color.rgb(94, 108, 116));
                leadRow.addView(label, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1));

                Spinner spinner = new Spinner(context);
                List<String> labels = new ArrayList<>();
                for (int minutes : NOTIFICATION_LEADS) {
                    labels.add(minutes == 0 ? "При начале" : "За " + minutes + " мин.");
                }
                ArrayAdapter<String> leadAdapter = new ArrayAdapter<>(context,
                        android.R.layout.simple_spinner_item, labels);
                leadAdapter.setDropDownViewResource(
                        android.R.layout.simple_spinner_dropdown_item);
                spinner.setAdapter(leadAdapter);
                int currentLead = leadMinutesByID.containsKey(item.id)
                        ? leadMinutesByID.get(item.id) : defaultLead;
                spinner.setSelection(indexOfLeadValue(currentLead), false);
                spinner.setOnItemSelectedListener(new SimpleItemSelectedListener(leadPosition ->
                        leadMinutesByID.put(item.id, NOTIFICATION_LEADS[leadPosition])));
                int spinnerWidth = Math.round(170 * context.getResources()
                        .getDisplayMetrics().density);
                leadRow.addView(spinner, new LinearLayout.LayoutParams(
                        spinnerWidth, ViewGroup.LayoutParams.WRAP_CONTENT));
                row.addView(leadRow, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            return row;
        }

        private static int indexOfLeadValue(int value) {
            for (int i = 0; i < NOTIFICATION_LEADS.length; i++) {
                if (NOTIFICATION_LEADS[i] == value) return i;
            }
            return 2;
        }
    }
}
