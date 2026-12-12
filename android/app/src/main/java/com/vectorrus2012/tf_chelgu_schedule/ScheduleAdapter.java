package com.vectorrus2012.tf_chelgu_schedule;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

final class ScheduleAdapter extends BaseAdapter {
    private static final int TYPE_DAY = 0;
    private static final int TYPE_LESSON = 1;
    private final Context context;
    private final List<Row> rows = new ArrayList<>();
    private Models.TargetKind kind = Models.TargetKind.GROUP;

    private static final class Row {
        final Models.ScheduleDay day;
        final Models.Lesson lesson;
        Row(Models.ScheduleDay day, Models.Lesson lesson) {
            this.day = day;
            this.lesson = lesson;
        }
    }

    ScheduleAdapter(Context context) {
        this.context = context;
    }

    void setData(List<Models.ScheduleDay> days, Models.TargetKind kind) {
        rows.clear();
        this.kind = kind;
        for (Models.ScheduleDay day : days) {
            rows.add(new Row(day, null));
            if (day.lessons.isEmpty()) rows.add(new Row(day, new Models.Lesson()));
            else for (Models.Lesson lesson : day.lessons) rows.add(new Row(day, lesson));
        }
        notifyDataSetChanged();
    }

    @Override public int getCount() { return rows.size(); }
    @Override public Object getItem(int position) { return rows.get(position); }
    @Override public long getItemId(int position) { return position; }
    @Override public int getViewTypeCount() { return 2; }
    @Override public int getItemViewType(int position) {
        return rows.get(position).lesson == null ? TYPE_DAY : TYPE_LESSON;
    }
    @Override public boolean isEnabled(int position) { return false; }

    @Override public View getView(int position, View convertView, ViewGroup parent) {
        Row row = rows.get(position);
        return row.lesson == null ? dayView(row.day) : lessonView(row.lesson);
    }

    private View dayView(Models.ScheduleDay day) {
        TextView view = new TextView(context);
        view.setTextColor(Color.rgb(139, 30, 36));
        view.setTextSize(17);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setPadding(dp(20), dp(20), dp(18), dp(8));
        String formatted = day.date;
        try {
            Date value = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(day.date);
            if (value != null) formatted = new SimpleDateFormat("d MMMM", new Locale("ru"))
                    .format(value);
        } catch (Exception ignored) {}
        String week = day.weekNumber > 0 ? " · неделя " + day.weekNumber : "";
        view.setText(day.weekday + ", " + formatted + week);
        return view;
    }

    private View lessonView(Models.Lesson lesson) {
        boolean empty = lesson.discipline == null || lesson.discipline.isEmpty();
        LinearLayout outer = new LinearLayout(context);
        outer.setOrientation(LinearLayout.HORIZONTAL);
        outer.setGravity(Gravity.TOP);
        outer.setPadding(dp(14), dp(5), dp(14), dp(7));

        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setPadding(dp(14), dp(13), dp(14), dp(13));
        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.WHITE);
        background.setCornerRadius(dp(14));
        background.setStroke(dp(1), Color.rgb(222, 229, 234));
        card.setBackground(background);
        outer.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView number = new TextView(context);
        number.setGravity(Gravity.CENTER);
        number.setTextColor(Color.WHITE);
        number.setTextSize(16);
        number.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        number.setText(empty ? "—" : safe(lesson.number));
        GradientDrawable badge = new GradientDrawable();
        badge.setColor(empty ? Color.rgb(142, 154, 164) : Color.rgb(139, 30, 36));
        badge.setCornerRadius(dp(10));
        number.setBackground(badge);
        LinearLayout.LayoutParams badgeParams = new LinearLayout.LayoutParams(dp(46), dp(46));
        badgeParams.setMargins(0, 0, dp(13), 0);
        card.addView(number, badgeParams);

        LinearLayout textColumn = new LinearLayout(context);
        textColumn.setOrientation(LinearLayout.VERTICAL);
        card.addView(textColumn, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView title = text(context, empty ? "Занятий нет" : safe(lesson.discipline), 16,
                Color.rgb(26, 34, 39), true);
        textColumn.addView(title);
        if (empty) return outer;

        String format = safe(lesson.format);
        String timeLine = Models.join(" · ", safe(lesson.time), format);
        addIfPresent(textColumn, timeLine, 14, Color.rgb(85, 99, 108));

        String people;
        if (kind == Models.TargetKind.GROUP) {
            people = Models.join(", ", safe(lesson.teacher), safe(lesson.teacherTitle));
        } else if (kind == Models.TargetKind.TEACHER) {
            people = lesson.groups.isEmpty() ? "" : "Группы: " + joinList(lesson.groups);
        } else {
            String groups = lesson.groups.isEmpty() ? "" : "Группы: " + joinList(lesson.groups);
            people = Models.join(" · ", safe(lesson.teacher), groups);
        }
        addIfPresent(textColumn, people, 14, Color.rgb(50, 65, 74));
        if (kind != Models.TargetKind.AUDITORIUM && !safe(lesson.auditorium).isEmpty()) {
            addIfPresent(textColumn, "Аудитория " + lesson.auditorium, 14, Color.rgb(50, 65, 74));
        }
        if (lesson.special) {
            addIfPresent(textColumn, "★ По специальному объявлению", 13, Color.rgb(177, 82, 19));
        }
        return outer;
    }

    private void addIfPresent(LinearLayout parent, String value, int size, int color) {
        if (value == null || value.trim().isEmpty()) return;
        TextView view = text(context, value, size, color, false);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(4);
        parent.addView(view, params);
    }

    private static TextView text(Context context, String value, int size, int color, boolean bold) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setLineSpacing(0, 1.08f);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private static String safe(String value) { return value == null ? "" : value; }
    private static String joinList(List<String> values) {
        StringBuilder builder = new StringBuilder();
        for (String value : values) {
            if (builder.length() > 0) builder.append(", ");
            builder.append(value);
        }
        return builder.toString();
    }
    private int dp(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
