package com.vectorrus2012.tf_chelgu_schedule;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.util.List;

final class ScheduleSnapshotRenderer {
    private static final int BRAND = Color.rgb(139, 30, 36);
    private static final int BACKGROUND = Color.rgb(243, 246, 248);
    private static final long MAX_PIXELS = 24_000_000L;
    private static final int MAX_HEIGHT = 16_000;

    static byte[] render(Context context, String title, String subtitle, String period,
                         List<Models.ScheduleDay> days, Models.TargetKind kind) {
        if (days == null || days.isEmpty()) return null;
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BACKGROUND);

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(context, 22), dp(context, 20),
                dp(context, 22), dp(context, 20));
        header.setBackgroundColor(BRAND);
        header.addView(text(context, "Расписание ТФ ЧелГУ", 24, Color.WHITE, true));
        TextView selected = text(context, title, 19, Color.WHITE, true);
        LinearLayout.LayoutParams selectedParams = wrap();
        selectedParams.topMargin = dp(context, 6);
        header.addView(selected, selectedParams);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView subtitleView = text(context, subtitle, 14,
                    Color.rgb(242, 207, 209), false);
            LinearLayout.LayoutParams subtitleParams = wrap();
            subtitleParams.topMargin = dp(context, 4);
            header.addView(subtitleView, subtitleParams);
        }
        TextView periodView = text(context, period, 14, Color.WHITE, false);
        LinearLayout.LayoutParams periodParams = wrap();
        periodParams.topMargin = dp(context, 7);
        header.addView(periodView, periodParams);
        root.addView(header, matchWrap());

        LinearLayout schedule = new LinearLayout(context);
        schedule.setOrientation(LinearLayout.VERTICAL);
        schedule.setPadding(0, dp(context, 5), 0, dp(context, 18));
        ScheduleAdapter adapter = new ScheduleAdapter(context);
        adapter.setData(days, kind);
        for (int position = 0; position < adapter.getCount(); position++) {
            View row = adapter.getView(position, null, schedule);
            schedule.addView(row, matchWrap());
        }
        root.addView(schedule, matchWrap());

        int width = Math.max(context.getResources().getDisplayMetrics().widthPixels,
                dp(context, 420));
        int widthSpec = View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY);
        int heightSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        root.measure(widthSpec, heightSpec);
        int fullHeight = Math.max(1, root.getMeasuredHeight());
        root.layout(0, 0, width, fullHeight);

        double scale = Math.min(1.0, (double) MAX_HEIGHT / fullHeight);
        double scaledPixels = width * scale * fullHeight * scale;
        if (scaledPixels > MAX_PIXELS) {
            scale *= Math.sqrt(MAX_PIXELS / scaledPixels);
        }
        int outputWidth = Math.max(1, (int) Math.round(width * scale));
        int outputHeight = Math.max(1, (int) Math.round(fullHeight * scale));

        try {
            Bitmap bitmap = Bitmap.createBitmap(outputWidth, outputHeight, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            canvas.drawColor(BACKGROUND);
            canvas.scale((float) scale, (float) scale);
            root.draw(canvas);
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            boolean compressed = bitmap.compress(Bitmap.CompressFormat.PNG, 100, output);
            bitmap.recycle();
            return compressed ? output.toByteArray() : null;
        } catch (OutOfMemoryError error) {
            return null;
        }
    }

    private static TextView text(Context context, String value, int size,
                                 int color, boolean bold) {
        TextView view = new TextView(context);
        view.setText(value == null ? "" : value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.START);
        view.setLineSpacing(0, 1.08f);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private ScheduleSnapshotRenderer() {}
}
