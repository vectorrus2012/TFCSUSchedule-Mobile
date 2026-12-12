package com.vectorrus2012.tf_chelgu_schedule;

import android.Manifest;
import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;

import org.json.JSONException;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class NotificationScheduler {
    static final String CHANNEL_ID = "lesson_reminders";
    static final String KEY_ENABLED = "notifications_enabled";
    static final String KEY_LEAD_MINUTES = "notification_lead_minutes";
    static final String KEY_STATUS = "notification_status";
    private static final String KEY_ALARM_IDS = "notification_alarm_ids";
    private static final String ACTION_LESSON = "ru.tfcsu.schedule.LESSON_REMINDER";
    private static final int JOB_ID = 2204;
    private static final int MAX_ALARMS = 64;
    private static final Pattern START_TIME = Pattern.compile("^\\s*(\\d{1,2}):(\\d{2})");
    private static final ExecutorService ALARM_EXECUTOR = Executors.newSingleThreadExecutor();
    private static boolean refreshing;
    private static boolean refreshAgain;

    static void initialize(Context context) {
        createChannel(context);
        SharedPreferences preferences = preferences(context);
        if (preferences.getBoolean(KEY_ENABLED, false)) {
            schedulePeriodicRefresh(context);
            refresh(context, null);
        }
    }

    static void createChannel(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) return;
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                "Напоминания о парах",
                NotificationManager.IMPORTANCE_HIGH
        );
        channel.setDescription("Уведомления перед началом отслеживаемых пар");
        channel.enableVibration(true);
        try {
            manager.createNotificationChannel(channel);
        } catch (RuntimeException ignored) {
            // Some OEM notification services can temporarily reject channel operations.
        }
    }

    static void refresh(Context source, Runnable completion) {
        Context context = source.getApplicationContext();
        SharedPreferences preferences = preferences(context);
        if (!preferences.getBoolean(KEY_ENABLED, false)) {
            cancelAll(context);
            finish(completion);
            return;
        }
        if (!canNotify(context)) {
            setStatus(preferences, "Разрешите уведомления в настройках системы");
            finish(completion);
            return;
        }

        List<TrackingStore.TrackedTarget> targets = TrackingStore.all(preferences);
        if (targets.isEmpty()) {
            cancelAlarms(context, preferences);
            setStatus(preferences, "Выберите, какие пары отслеживать");
            finish(completion);
            return;
        }

        synchronized (NotificationScheduler.class) {
            if (refreshing) {
                refreshAgain = true;
                finish(completion);
                return;
            }
            refreshing = true;
        }

        setStatus(preferences, "Обновляем уведомления…");
        ApiClient api = new ApiClient();
        Map<String, NotificationEvent> events = new HashMap<>();
        AtomicInteger remaining = new AtomicInteger(targets.size());
        AtomicInteger failures = new AtomicInteger();
        String from = apiDate(new Date());
        Calendar end = Calendar.getInstance();
        end.add(Calendar.DAY_OF_MONTH, 13);
        String to = apiDate(end.getTime());

        for (TrackingStore.TrackedTarget target : targets) {
            String cacheKey = notificationCacheKey(target);
            String path = target.kind.schedulePath + "?" + target.kind.idParameter + "="
                    + target.selection.id + "&date_from=" + from + "&date_to=" + to;
            api.get(path, new ApiClient.Callback() {
                @Override public void onSuccess(String json) {
                    preferences.edit().putString(cacheKey, json).apply();
                    collect(events, target, json);
                    completeOne(context, preferences, api, events, failures.get(),
                            targets.size(), remaining, completion);
                }

                @Override public void onError(String message) {
                    failures.incrementAndGet();
                    String cached = preferences.getString(cacheKey, "");
                    if (!cached.isEmpty()) collect(events, target, cached);
                    completeOne(context, preferences, api, events, failures.get(),
                            targets.size(), remaining, completion);
                }
            });
        }
    }

    static void disable(Context context) {
        SharedPreferences preferences = preferences(context);
        cancelAll(context);
        setStatus(preferences, "Уведомления выключены");
    }

    static String currentStatus(Context context) {
        return preferences(context).getString(KEY_STATUS, "Выберите, какие пары отслеживать");
    }

    static boolean canNotify(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        NotificationManager manager = (NotificationManager)
                context.getSystemService(Context.NOTIFICATION_SERVICE);
        try {
            return manager != null && manager.areNotificationsEnabled();
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    static void schedulePeriodicRefresh(Context context) {
        try {
            JobScheduler scheduler = (JobScheduler)
                    context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (scheduler == null) return;
            JobInfo job = new JobInfo.Builder(JOB_ID,
                    new ComponentName(context, NotificationRefreshJobService.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .setPeriodic(12L * 60L * 60L * 1000L)
                    .build();
            scheduler.schedule(job);
        } catch (RuntimeException ignored) {
            // A vendor JobScheduler restriction must not terminate the application.
        }
    }

    private static void completeOne(Context context, SharedPreferences preferences,
                                    ApiClient api, Map<String, NotificationEvent> events,
                                    int failures, int targetCount, AtomicInteger remaining,
                                    Runnable completion) {
        if (remaining.decrementAndGet() != 0) return;
        api.close();
        Map<String, NotificationEvent> snapshot;
        synchronized (events) {
            snapshot = new HashMap<>(events);
        }
        ALARM_EXECUTOR.execute(() -> completeRefresh(context, preferences, snapshot,
                failures, targetCount, completion));
    }

    private static void completeRefresh(Context context, SharedPreferences preferences,
                                        Map<String, NotificationEvent> events,
                                        int failures, int targetCount,
                                        Runnable completion) {
        boolean shouldRefreshAgain = false;
        try {
            if (!preferences.getBoolean(KEY_ENABLED, false) || !canNotify(context)) {
                cancelAlarms(context, preferences);
                setStatus(preferences, preferences.getBoolean(KEY_ENABLED, false)
                        ? "Разрешите уведомления в настройках системы"
                        : "Уведомления выключены");
            } else if (events.isEmpty() && failures >= targetCount) {
                setStatus(preferences, "Не удалось обновить уведомления");
            } else {
                AlarmScheduleResult result = replaceAlarms(context, preferences, events);
                String status = result.scheduled == 0 && !result.systemRejected
                        ? "Ближайших пар для уведомлений нет"
                        : "Запланировано уведомлений: " + result.scheduled;
                if (result.systemRejected) {
                    status += " из " + result.attempted + " · ограничение системы";
                } else if (result.totalCandidates > result.attempted) {
                    status += " · выбраны ближайшие " + result.attempted;
                }
                if (failures > 0) status += " · использован кэш: " + failures;
                setStatus(preferences, status);
            }
        } catch (RuntimeException ignored) {
            setStatus(preferences, "Система ограничила планирование уведомлений");
        } finally {
            if (preferences.getBoolean(KEY_ENABLED, false)) schedulePeriodicRefresh(context);
            synchronized (NotificationScheduler.class) {
                refreshing = false;
                shouldRefreshAgain = refreshAgain;
                refreshAgain = false;
            }
            finish(completion);
        }
        if (shouldRefreshAgain) refresh(context, null);
    }

    private static void collect(Map<String, NotificationEvent> events,
                                TrackingStore.TrackedTarget target,
                                String json) {
        try {
            Models.ScheduleResult schedule = Models.parseSchedule(json);
            long now = System.currentTimeMillis();
            String reason = reason(target);
            for (Models.ScheduleDay day : schedule.days) {
                for (Models.Lesson lesson : day.lessons) {
                    long start = lessonStart(day.date, lesson.time);
                    if (start <= 0) continue;
                    long fireAt = start - target.leadMinutes * 60_000L;
                    if (fireAt <= now + 1_000L) continue;
                    String key = day.date + "|" + start + "|" + lesson.discipline + "|"
                            + lesson.auditorium + "|" + target.leadMinutes;
                    synchronized (events) {
                        NotificationEvent event = events.get(key);
                        if (event == null) {
                            event = new NotificationEvent(key, fireAt, start, lesson,
                                    target.leadMinutes);
                            events.put(key, event);
                        }
                        event.reasons.add(reason);
                    }
                }
            }
        } catch (JSONException ignored) {}
    }

    private static AlarmScheduleResult replaceAlarms(Context context,
                                                     SharedPreferences preferences,
                                                     Map<String, NotificationEvent> values) {
        cancelAlarms(context, preferences);
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (manager == null) return new AlarmScheduleResult(0, 0, values.size(), true);

        List<NotificationEvent> events = new ArrayList<>(values.values());
        Collections.sort(events, Comparator.comparingLong(event -> event.fireAt));
        int totalCandidates = events.size();
        if (events.size() > MAX_ALARMS) events = events.subList(0, MAX_ALARMS);
        Set<String> requestCodes = new HashSet<>();
        Set<Integer> usedCodes = new HashSet<>();
        int scheduled = 0;
        boolean systemRejected = false;

        for (NotificationEvent event : events) {
            int requestCode = event.key.hashCode() & 0x7fffffff;
            while (usedCodes.contains(requestCode)) requestCode++;
            usedCodes.add(requestCode);
            Intent intent = new Intent(context, NotificationReceiver.class);
            intent.setAction(ACTION_LESSON);
            intent.putExtra("notification_id", requestCode);
            intent.putExtra("title", event.leadMinutes == 0
                    ? "Пара начинается" : "Пара через " + event.leadMinutes + " мин.");
            intent.putExtra("body", event.body());
            PendingIntent pending = null;
            try {
                pending = PendingIntent.getBroadcast(
                        context,
                        requestCode,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                );
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, event.fireAt, pending);
                requestCodes.add(String.valueOf(requestCode));
                scheduled++;
            } catch (RuntimeException ignored) {
                if (pending != null) pending.cancel();
                systemRejected = true;
                break;
            }
        }
        preferences.edit().putStringSet(KEY_ALARM_IDS, requestCodes).apply();
        return new AlarmScheduleResult(scheduled, events.size(), totalCandidates, systemRejected);
    }

    private static void cancelAll(Context context) {
        SharedPreferences preferences = preferences(context);
        cancelAlarms(context, preferences);
        JobScheduler scheduler = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (scheduler != null) {
            try {
                scheduler.cancel(JOB_ID);
            } catch (RuntimeException ignored) {}
        }
        NotificationManager manager = (NotificationManager)
                context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            try {
                manager.cancelAll();
            } catch (RuntimeException ignored) {}
        }
    }

    private static void cancelAlarms(Context context, SharedPreferences preferences) {
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        Set<String> ids = preferences.getStringSet(KEY_ALARM_IDS, Collections.emptySet());
        for (String value : new HashSet<>(ids)) {
            try {
                int requestCode = Integer.parseInt(value);
                Intent intent = new Intent(context, NotificationReceiver.class);
                intent.setAction(ACTION_LESSON);
                PendingIntent pending = PendingIntent.getBroadcast(
                        context,
                        requestCode,
                        intent,
                        PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE
                );
                if (pending != null) {
                    if (manager != null) manager.cancel(pending);
                    pending.cancel();
                }
            } catch (Exception ignored) {}
        }
        preferences.edit().remove(KEY_ALARM_IDS).apply();
    }

    private static long lessonStart(String date, String time) {
        try {
            Matcher matcher = START_TIME.matcher(time == null ? "" : time);
            if (!matcher.find()) return -1;
            SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd H:mm", Locale.US);
            formatter.setLenient(false);
            formatter.setTimeZone(TimeZone.getTimeZone("Asia/Yekaterinburg"));
            Date value = formatter.parse(date + " " + matcher.group(1) + ":" + matcher.group(2));
            return value == null ? -1 : value.getTime();
        } catch (Exception ignored) {
            return -1;
        }
    }

    private static String reason(TrackingStore.TrackedTarget target) {
        switch (target.kind) {
            case GROUP: return "группа " + target.selection.title;
            case TEACHER: return "преподаватель " + target.selection.title;
            default: return target.selection.title.toLowerCase(new Locale("ru"));
        }
    }

    private static String notificationCacheKey(TrackingStore.TrackedTarget target) {
        return "notification_schedule_" + target.kind.name() + "_" + target.selection.id;
    }

    private static String apiDate(Date value) {
        SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        formatter.setTimeZone(TimeZone.getTimeZone("Asia/Yekaterinburg"));
        return formatter.format(value);
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE);
    }

    private static void setStatus(SharedPreferences preferences, String value) {
        preferences.edit().putString(KEY_STATUS, value).apply();
    }

    private static void finish(Runnable completion) {
        if (completion != null) completion.run();
    }

    private static final class NotificationEvent {
        final String key;
        final long fireAt;
        final long lessonStart;
        final Models.Lesson lesson;
        final int leadMinutes;
        final Set<String> reasons = new HashSet<>();

        NotificationEvent(String key, long fireAt, long lessonStart, Models.Lesson lesson,
                          int leadMinutes) {
            this.key = key;
            this.fireAt = fireAt;
            this.lessonStart = lessonStart;
            this.lesson = lesson;
            this.leadMinutes = leadMinutes;
        }

        String body() {
            List<String> details = new ArrayList<>();
            if (!lesson.discipline.isEmpty()) details.add(lesson.discipline);
            if (!lesson.time.isEmpty()) details.add(lesson.time);
            if (!lesson.auditorium.isEmpty()) details.add("ауд. " + lesson.auditorium);
            List<String> sortedReasons = new ArrayList<>(reasons);
            Collections.sort(sortedReasons);
            return Models.join(" · ", details.toArray(new String[0]))
                    + "\nОтслеживание: " + Models.join(", ", sortedReasons.toArray(new String[0]));
        }
    }

    private static final class AlarmScheduleResult {
        final int scheduled;
        final int attempted;
        final int totalCandidates;
        final boolean systemRejected;

        AlarmScheduleResult(int scheduled, int attempted, int totalCandidates,
                            boolean systemRejected) {
            this.scheduled = scheduled;
            this.attempted = attempted;
            this.totalCandidates = totalCandidates;
            this.systemRejected = systemRejected;
        }
    }

    private NotificationScheduler() {}
}
