package com.vectorrus2012.tf_chelgu_schedule;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class ApiClient {
    static final String BASE_URL = "http://tfcsu.ru:8100/";
    private final ExecutorService executor = Executors.newFixedThreadPool(3);
    private final Handler main = new Handler(Looper.getMainLooper());

    interface Callback {
        void onSuccess(String json);
        void onError(String message);
    }

    void get(String relativeURL, Callback callback) {
        executor.execute(() -> {
            HttpURLConnection connection = null;
            try {
                URL url = new URL(BASE_URL + relativeURL);
                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("GET");
                connection.setConnectTimeout(12_000);
                connection.setReadTimeout(20_000);
                connection.setRequestProperty("Accept", "application/json");
                connection.setRequestProperty("User-Agent", "TFCSUSchedule-Android/2.2");
                int code = connection.getResponseCode();
                InputStream stream = code >= 200 && code < 300
                        ? connection.getInputStream() : connection.getErrorStream();
                String body = read(stream);
                if (code >= 200 && code < 300) {
                    main.post(() -> callback.onSuccess(body));
                } else {
                    String message = "Сервер вернул код " + code;
                    try {
                        String detail = new JSONObject(body).optString("error", "");
                        if (!detail.isEmpty()) message = detail;
                    } catch (Exception ignored) {}
                    String finalMessage = message;
                    main.post(() -> callback.onError(finalMessage));
                }
            } catch (Exception exception) {
                String message = exception.getMessage();
                if (message == null || message.trim().isEmpty()) message = "Ошибка соединения";
                String finalMessage = message;
                main.post(() -> callback.onError(finalMessage));
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    void close() {
        executor.shutdownNow();
    }

    private static String read(InputStream stream) throws Exception {
        if (stream == null) return "";
        BufferedReader reader = new BufferedReader(
                new InputStreamReader(stream, StandardCharsets.UTF_8));
        StringBuilder builder = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) builder.append(line);
        reader.close();
        return builder.toString();
    }
}
