package com.vectorrus2012.tf_chelgu_schedule;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class Models {
    enum TargetKind {
        GROUP("Группа", "api/groups/", "api/schedule/", "group_id"),
        TEACHER("Преподаватель", "api/teachers/", "api/teacher_schedule/", "teacher_id"),
        AUDITORIUM("Аудитория", "api/auditoriums/", "api/auditorium_schedule/", "auditorium_id");

        final String label;
        final String listPath;
        final String schedulePath;
        final String idParameter;

        TargetKind(String label, String listPath, String schedulePath, String idParameter) {
            this.label = label;
            this.listPath = listPath;
            this.schedulePath = schedulePath;
            this.idParameter = idParameter;
        }

        @Override public String toString() { return label; }
    }

    static final class Selection {
        final int id;
        final String title;
        final String subtitle;

        Selection(int id, String title, String subtitle) {
            this.id = id;
            this.title = title;
            this.subtitle = subtitle;
        }

        String searchableText() {
            return (title + " " + subtitle).toLowerCase(new Locale("ru"));
        }
    }

    static final class Lesson {
        String number;
        String time;
        String discipline;
        String format;
        String teacher;
        String teacherTitle;
        String auditorium;
        boolean special;
        final List<String> groups = new ArrayList<>();
    }

    static final class ScheduleDay {
        String date;
        String weekday;
        int weekNumber;
        final List<Lesson> lessons = new ArrayList<>();
    }

    static final class ScheduleResult {
        String updatedAt;
        final List<ScheduleDay> days = new ArrayList<>();
    }

    static List<Selection> parseSelections(TargetKind kind, String raw) throws JSONException {
        JSONObject root = new JSONObject(raw);
        String key = kind == TargetKind.GROUP ? "groups"
                : kind == TargetKind.TEACHER ? "teachers" : "auditoriums";
        JSONArray rows = root.getJSONArray(key);
        List<Selection> result = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.getJSONObject(i);
            int id = row.getInt("id");
            if (kind == TargetKind.GROUP) {
                String title = row.optString("title", "Без названия");
                String form = row.optString("form_of_education_label", "");
                String course = row.has("course") ? row.optInt("course") + " курс" : "";
                String faculty = nullableString(row, "faculty");
                result.add(new Selection(id, title, join(" · ", form, course, faculty)));
            } else if (kind == TargetKind.TEACHER) {
                String name = row.optString("name", "Без имени");
                result.add(new Selection(id, name, row.optString("title", "")));
            } else {
                int building = row.optInt("building");
                int number = row.optInt("number");
                String title = number > 0 ? "Аудитория " + number : "Аудитория не указана";
                String subtitle = building > 0 ? "Корпус " + building : "Корпус не указан";
                result.add(new Selection(id, title, subtitle));
            }
        }
        return result;
    }

    static ScheduleResult parseSchedule(String raw) throws JSONException {
        JSONObject root = new JSONObject(raw);
        ScheduleResult result = new ScheduleResult();
        result.updatedAt = nullableString(root, "updated_at");
        JSONArray days = root.getJSONArray("days");
        for (int i = 0; i < days.length(); i++) {
            JSONObject dayObject = days.getJSONObject(i);
            ScheduleDay day = new ScheduleDay();
            day.date = dayObject.optString("date", "");
            day.weekday = dayObject.optString("weekday", "");
            day.weekNumber = dayObject.optInt("week_number", 0);
            JSONArray lessons = dayObject.optJSONArray("lessons");
            if (lessons != null) {
                for (int j = 0; j < lessons.length(); j++) {
                    JSONObject object = lessons.getJSONObject(j);
                    Lesson lesson = new Lesson();
                    lesson.number = nullableString(object, "number");
                    lesson.time = nullableString(object, "time");
                    lesson.discipline = nullableString(object, "discipline");
                    lesson.format = nullableString(object, "format");
                    lesson.teacher = nullableString(object, "teacher");
                    lesson.teacherTitle = nullableString(object, "teacher_title");
                    lesson.auditorium = nullableString(object, "auditorium");
                    lesson.special = object.optBoolean("is_special", false);
                    JSONArray groups = object.optJSONArray("groups");
                    if (groups != null) {
                        for (int k = 0; k < groups.length(); k++) {
                            String group = groups.optString(k, "");
                            if (!group.isEmpty()) lesson.groups.add(group);
                        }
                    }
                    day.lessons.add(lesson);
                }
            }
            result.days.add(day);
        }
        return result;
    }

    static String nullableString(JSONObject object, String key) {
        Object value = object.opt(key);
        if (value == null || value == JSONObject.NULL) return "";
        return String.valueOf(value);
    }

    static String join(String separator, String... values) {
        StringBuilder builder = new StringBuilder();
        for (String value : values) {
            if (value == null || value.trim().isEmpty()) continue;
            if (builder.length() > 0) builder.append(separator);
            builder.append(value.trim());
        }
        return builder.toString();
    }

    private Models() {}
}
