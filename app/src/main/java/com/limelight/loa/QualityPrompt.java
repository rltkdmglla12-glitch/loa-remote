package com.limelight.loa;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Offers to reconnect at a lower bitrate when the connection stays poor. The bitrate is fixed when
 * the stream starts, so lowering it means reconnecting; the player decides when, so that a fight is
 * never cut off without warning.
 */
public class QualityPrompt {
    /** How long the connection has to stay poor, and then good, before the offer shows or goes. */
    private static final long SHOW_AFTER_MS = 4000, HIDE_AFTER_MS = 10000;
    /** Below this the picture gets too blurry to read skill pictures. */
    public static final int MIN_KBPS = 3000;

    public interface Lower {
        void to(int kbps);
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final LinearLayout box;
    private final int lowerTo;
    private boolean poor, dismissed;
    private final Runnable show = this::show, hide = this::hide;

    public QualityPrompt(Context context, FrameLayout parent, int kbps, Lower lower) {
        lowerTo = offer(kbps);
        float dp = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 1,
                context.getResources().getDisplayMetrics());

        box = new LinearLayout(context);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setVisibility(View.GONE);

        TextView ok = button(context, dp, "회선 불안정: 화질 낮추기 (" + kbps / 1000 + " → "
                + lowerTo / 1000 + " Mbps, 몇 초 다시 연결)");
        ok.setOnClickListener(v -> {
            hide();
            lower.to(lowerTo);
        });
        TextView no = button(context, dp, "✕");
        no.setOnClickListener(v -> {
            // Not again in this session
            dismissed = true;
            hide();
        });
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        gap.leftMargin = Math.round(6 * dp);
        box.addView(ok);
        box.addView(no, gap);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        // Below the settings toolbar
        lp.topMargin = Math.round(60 * dp);
        parent.addView(box, lp);
    }

    /** A bit over half, in whole megabits. */
    static int lowered(int kbps) {
        return Math.max(MIN_KBPS, Math.round(kbps * .6f / 1000) * 1000);
    }

    private static TextView button(Context context, float dp, String text) {
        TextView t = new TextView(context);
        t.setText(text);
        t.setTextColor(Color.WHITE);
        t.setTextSize(14);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(Math.round(44 * dp));
        t.setMinWidth(Math.round(48 * dp));
        t.setPadding(Math.round(12 * dp), 0, Math.round(12 * dp), 0);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF0A0402A);
        bg.setCornerRadius(10 * dp);
        t.setBackground(bg);
        return t;
    }

    /** Called with each report from the stream: true when it is poor. */
    public void report(boolean nowPoor) {
        if (nowPoor == poor) {
            return;
        }
        poor = nowPoor;
        if (poor) {
            handler.removeCallbacks(hide);
            if (box.getVisibility() != View.VISIBLE && !dismissed && lowerTo > 0) {
                handler.postDelayed(show, SHOW_AFTER_MS);
            }
        } else {
            handler.removeCallbacks(show);
            if (box.getVisibility() == View.VISIBLE) {
                handler.postDelayed(hide, HIDE_AFTER_MS);
            }
        }
    }

    private void show() {
        box.setVisibility(View.VISIBLE);
    }

    private void hide() {
        handler.removeCallbacks(show);
        handler.removeCallbacks(hide);
        box.setVisibility(View.GONE);
    }

    public void stop() {
        hide();
    }

    /** The bitrate offered, or 0 when it is already as low as it goes. */
    static int offer(int kbps) {
        return kbps > MIN_KBPS ? lowered(kbps) : 0;
    }
}
