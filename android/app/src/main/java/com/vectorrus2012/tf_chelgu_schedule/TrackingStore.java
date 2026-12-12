package com.vectorrus2012.tf_chelgu_schedule;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

final class TrackingStore {
    static final class TrackedTarget {
        final Models.TargetKind kind;
        final Models.Selection selection;
        final int leadMinutes;

        TrackedTarget(Models.TargetKind kind, Models.Selection selection, int leadMinutes) {
            this.kind = kind;
            this.selection = selection;
            this.leadMinutes = leadMinutes;
        }
    }

    static List<Models.Selection> load(SharedPreferences preferences, Models.TargetKind kind) {
        List<Models.Selection> result = new ArrayList<>();
        for (TrackedTarget target : loadTargets(preferences, kind)) {
            result.add(target.selection);
        }
        return result;
    }

    static List<TrackedTarget> loadTargets(SharedPreferences preferences,
                                           Models.TargetKind kind) {
        List<TrackedTarget> result = new ArrayList<>();
        String raw = preferences.getString(key(kind), "[]");
        int fallbackLead = preferences.getInt(NotificationScheduler.KEY_LEAD_MINUTES, 10);
        try {
            JSONArray values = new JSONArray(raw);
            for (int i = 0; i < values.length(); i++) {
                JSONObject item = values.getJSONObject(i);
                Models.Selection selection = new Models.Selection(
                        item.getInt("id"),
                        item.optString("title", ""),
                        item.optString("subtitle", "")
                );
                result.add(new TrackedTarget(kind, selection,
                        normalizedLead(item.optInt("lead_minutes", fallbackLead))));
            }
        } catch (Exception ignored) {}
        return result;
    }

    static void save(SharedPreferences preferences, Models.TargetKind kind,
                     List<Models.Selection> selections) {
        int defaultLead = preferences.getInt(NotificationScheduler.KEY_LEAD_MINUTES, 10);
        List<TrackedTarget> targets = new ArrayList<>();
        for (Models.Selection selection : selections) {
            targets.add(new TrackedTarget(kind, selection, defaultLead));
        }
        saveTargets(preferences, kind, targets);
    }

    static void saveTargets(SharedPreferences preferences, Models.TargetKind kind,
                            List<TrackedTarget> targets) {
        JSONArray values = new JSONArray();
        for (TrackedTarget target : targets) {
            Models.Selection selection = target.selection;
            JSONObject item = new JSONObject();
            try {
                item.put("id", selection.id);
                item.put("title", selection.title);
                item.put("subtitle", selection.subtitle);
                item.put("lead_minutes", normalizedLead(target.leadMinutes));
                values.put(item);
            } catch (Exception ignored) {}
        }
        preferences.edit().putString(key(kind), values.toString()).apply();
    }

    static List<TrackedTarget> all(SharedPreferences preferences) {
        List<TrackedTarget> result = new ArrayList<>();
        for (Models.TargetKind kind : Models.TargetKind.values()) {
            result.addAll(loadTargets(preferences, kind));
        }
        return result;
    }

    private static int normalizedLead(int value) {
        int[] allowed = {0, 5, 10, 15, 20, 30, 45, 60};
        for (int item : allowed) if (item == value) return value;
        return 10;
    }

    private static String key(Models.TargetKind kind) {
        return "tracked_" + kind.name();
    }

    private TrackingStore() {}
}
