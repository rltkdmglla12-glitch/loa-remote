package com.limelight.loa;

import android.annotation.SuppressLint;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;

/** One round on-screen control. Each is its own view so that Android splits touches between them. */
@SuppressLint("ViewConstructor")
class LoaButton extends View {
    static final int STICK = 0, KEY = 1, AIMED = 2, ITEM = 3, SETTINGS = 4, SWITCH = 5, LOCK = 6;
    /** The view is larger than the circle, leaving room for the key and pair labels. */
    static final float VIEW_SCALE = 1.3f;

    final String id;
    final int type;
    final char anchor;
    private final float homeX, homeY, homeSize;
    private final int color;
    private final LoaControls controls;

    float x, y, size;
    boolean off;
    private Boolean homeOff;

    String label = "";
    int vk;
    /** The key currently held down on the PC, or 0. Kept so that release always matches press. */
    int sentKey;
    private Rect mirror;
    private Drawable icon;

    private String pairLabel;
    private int pairVk, firstVk;
    /** Chosen by hand while on cooldown: stay until that cooldown is over. */
    private boolean pinned;
    private Rect pairMirror;
    private CooldownWatch watch, pairWatch;

    private int pointer = -1;
    private boolean held, dragged, onBadge;
    private float downX, downY, startCx, startCy, knobX, knobY;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint picture = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path clip = new Path();
    private final Rect src = new Rect();
    private final RectF dst = new RectF();

    LoaButton(LoaControls controls, String id, int type, char anchor, float x, float y, float size, int color) {
        super(controls.context());
        this.controls = controls;
        this.id = id;
        this.type = type;
        this.anchor = anchor;
        this.x = homeX = x;
        this.y = homeY = y;
        this.size = homeSize = size;
        this.color = color;
        ring.setStyle(Paint.Style.STROKE);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(Typeface.DEFAULT_BOLD);
    }

    LoaButton key(String label, int vk) {
        this.label = label;
        this.vk = vk;
        setContentDescription(label);
        return this;
    }

    LoaButton icon(int res) {
        icon = getContext().getDrawable(res);
        return this;
    }

    /** Shows the square of the game screen centred here, in 1920x1080 coordinates. */
    LoaButton mirror(int cx, int cy, int side) {
        mirror = new Rect(cx - side / 2, cy - side / 2, cx + side / 2, cy + side / 2);
        return this;
    }

    LoaButton pair(String label, int vk, int cx, int cy) {
        int side = mirror.width();
        watch = new CooldownWatch();
        pairWatch = new CooldownWatch();
        pairLabel = label;
        firstVk = this.vk;
        pairVk = vk;
        pairMirror = new Rect(cx - side / 2, cy - side / 2, cx + side / 2, cy + side / 2);
        return this;
    }

    boolean hasMirror() {
        return mirror != null;
    }

    boolean isSkill() {
        return pairLabel != null || id.equals("awk") || id.equals("awake");
    }

    boolean showsSecond() {
        return pairLabel != null && vk != firstVk;
    }

    void showSecond(boolean second) {
        if (pairLabel != null && showsSecond() != second) {
            swap();
            pinned = true;
        }
    }

    void relabel(String s) {
        if (!s.equals(label)) {
            label = s;
            setContentDescription(s);
            invalidate();
        }
    }

    void swap() {
        if (pairLabel == null) {
            return;
        }
        String l = label;
        int v = vk;
        Rect m = mirror;
        CooldownWatch w = watch;
        key(pairLabel, pairVk);
        mirror = pairMirror;
        pairLabel = l;
        pairVk = v;
        pairMirror = m;
        watch = pairWatch;
        pairWatch = w;
        pinned = false;
        invalidate();
    }

    /** Reads both skills' pictures and changes to the other skill once this one is on cooldown. */
    void watchCooldown(Bitmap icons, boolean maySwap) {
        if (pairLabel == null) {
            return;
        }
        watch.update(brightness(icons, mirror));
        pairWatch.update(brightness(icons, pairMirror));
        if (!watch.isCooling()) {
            pinned = false;
        }
        if (maySwap && !held && !pinned && watch.isCooling() && !pairWatch.isCooling()) {
            swap();
        }
    }

    /** Average brightness of each quarter, leaving out the key letter along the bottom. */
    private float[] brightness(Bitmap icons, Rect r) {
        float kx = icons.getWidth() / (float) LoaControls.BAR.width();
        float ky = icons.getHeight() / (float) LoaControls.BAR.height();
        int left = Math.round((r.left + r.width() * .1f - LoaControls.BAR.left) * kx);
        int top = Math.round((r.top + r.height() * .1f - LoaControls.BAR.top) * ky);
        int w = Math.round(r.width() * .8f * kx), h = Math.round(r.height() * .6f * ky);
        int[] px = new int[w * h];
        icons.getPixels(px, 0, w, left, top, w, h);
        float[] sum = new float[CooldownWatch.QUARTERS];
        int[] count = new int[CooldownWatch.QUARTERS];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int p = px[y * w + x], q = (y * 2 < h ? 0 : 2) + (x * 2 < w ? 0 : 1);
                sum[q] += Color.red(p) * .3f + Color.green(p) * .59f + Color.blue(p) * .11f;
                count[q]++;
            }
        }
        for (int q = 0; q < sum.length; q++) {
            sum[q] /= Math.max(1, count[q]);
        }
        return sum;
    }

    void resetPlace() {
        if (homeOff == null) {
            homeOff = off;
        }
        x = homeX;
        y = homeY;
        size = homeSize;
        off = homeOff;
    }

    // ---- Touch -----------------------------------------------------------------------------

    private float radius() {
        return getWidth() / VIEW_SCALE / 2;
    }

    private boolean inBadge(float tx, float ty) {
        float r = radius(), c = getWidth() / 2f;
        return pairLabel != null && Math.hypot(tx - (c - r * .82f), ty - (c - r * .82f)) < r * .42f;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                float c = getWidth() / 2f;
                boolean badge = !controls.isEditing() && inBadge(e.getX(), e.getY());
                if (!badge && Math.hypot(e.getX() - c, e.getY() - c) > radius() * 1.06f) {
                    // Outside the circle: let the touch reach the game
                    return false;
                }
                pointer = e.getPointerId(0);
                downX = screenX(e, 0);
                downY = screenY(e, 0);
                dragged = false;
                onBadge = badge;
                begin(e.getX() - c, e.getY() - c);
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                int i = e.findPointerIndex(pointer);
                if (i >= 0) {
                    float c = getWidth() / 2f;
                    drag(screenX(e, i) - downX, screenY(e, i) - downY, e.getX(i) - c, e.getY(i) - c);
                }
                return true;
            }
            case MotionEvent.ACTION_POINTER_UP:
                if (e.getPointerId(e.getActionIndex()) == pointer) {
                    end(false);
                }
                return true;
            case MotionEvent.ACTION_UP:
                end(false);
                return true;
            case MotionEvent.ACTION_CANCEL:
                end(true);
                return true;
        }
        return true;
    }

    // The view itself moves while it is being dragged in edit mode, so measure in the parent's space
    private float screenX(MotionEvent e, int i) {
        return getLeft() + e.getX(i);
    }

    private float screenY(MotionEvent e, int i) {
        return getTop() + e.getY(i);
    }

    private void begin(float fromX, float fromY) {
        if (controls.isEditing()) {
            startCx = getLeft() + getWidth() / 2f;
            startCy = getTop() + getHeight() / 2f;
            controls.select(this);
            return;
        }
        if (onBadge) {
            showSecond(!showsSecond());
            controls.showRow();
            return;
        }
        if (type == SETTINGS || type == LOCK) {
            return;
        }
        if (type == SWITCH) {
            controls.switchRow();
            return;
        }
        held = true;
        if (type == STICK) {
            steer(fromX, fromY);
        } else {
            controls.press(this);
        }
        invalidate();
    }

    private void drag(float dx, float dy, float fromX, float fromY) {
        if (controls.isEditing()) {
            if (!dragged && Math.hypot(dx, dy) < controls.dp(5)) {
                return;
            }
            if (!dragged) {
                dragged = true;
                controls.remember();
            }
            controls.dragTo(this, startCx + dx, startCy + dy);
        } else if (held && type == STICK) {
            steer(fromX, fromY);
        } else if (held && (type == AIMED || type == ITEM)) {
            float far = (float) Math.hypot(dx, dy);
            if (dragged || far > controls.dp(12)) {
                dragged = true;
                controls.aim(this, Math.atan2(dy, dx), Math.min(1f, far / controls.dp(90)));
            }
        }
    }

    private void steer(float fx, float fy) {
        float r = radius(), d = (float) Math.hypot(fx, fy);
        if (d > r * .18f) {
            float k = Math.min(r * .7f, d) / d;
            knobX = fx * k;
            knobY = fy * k;
            controls.move(Math.atan2(fy, fx));
        } else {
            knobX = knobY = 0;
            controls.stopMoving();
        }
        invalidate();
    }

    private void end(boolean cancelled) {
        if (pointer < 0) {
            return;
        }
        pointer = -1;
        if (controls.isEditing()) {
            if (dragged) {
                controls.save();
            }
        } else if (type == SETTINGS) {
            if (!cancelled) {
                controls.toggleSettings();
            }
        } else if (type == LOCK) {
            if (!cancelled) {
                controls.toggleLock();
            }
        } else if (held) {
            held = false;
            if (type == STICK) {
                knobX = knobY = 0;
                controls.stopMoving();
            } else {
                controls.release(this, cancelled);
            }
        }
        invalidate();
    }

    void cancelTouch() {
        if (type != SETTINGS && type != LOCK) {
            end(true);
        }
    }

    // ---- Drawing ---------------------------------------------------------------------------

    @Override
    protected void onDraw(Canvas canvas) {
        float c = getWidth() / 2f, r = radius();
        float line = Math.max(2f, r * .055f);

        if (type == STICK) {
            fill.setColor(0x4D091214);
            canvas.drawCircle(c, c, r, fill);
            ring(canvas, c, r - line / 2, 0x80FFFFFF, line);
            fill.setColor(0xB8EEF4F1);
            canvas.drawCircle(c + knobX, c + knobY, r * .42f, fill);
            selection(canvas, c, r, line);
            return;
        }

        fill.setColor(0xD90B1214);
        canvas.drawCircle(c, c, r, fill);

        Bitmap icons = controls.icons();
        if (mirror != null && icons != null) {
            float kx = icons.getWidth() / (float) LoaControls.BAR.width();
            float ky = icons.getHeight() / (float) LoaControls.BAR.height();
            src.set(Math.round((mirror.left - LoaControls.BAR.left) * kx),
                    Math.round((mirror.top - LoaControls.BAR.top) * ky),
                    Math.round((mirror.right - LoaControls.BAR.left) * kx),
                    Math.round((mirror.bottom - LoaControls.BAR.top) * ky));
            dst.set(c - r, c - r, c + r, c + r);
            clip.reset();
            clip.addCircle(c, c, r - line / 2, Path.Direction.CW);
            canvas.save();
            canvas.clipPath(clip);
            canvas.drawBitmap(icons, src, dst, picture);
            canvas.restore();
        } else if (icon != null) {
            int i = Math.round(r * .62f), m = Math.round(c);
            icon.setBounds(m - i, m - i, m + i, m + i);
            icon.draw(canvas);
        } else {
            label(canvas, label, c, c, r * .8f, Color.WHITE);
        }

        if (held) {
            fill.setColor(0x59FFFFFF);
            canvas.drawCircle(c, c, r, fill);
        }
        ring(canvas, c, r - line / 2, color, line);

        if (icon != null && !label.isEmpty()) {
            pill(canvas, label, c, c + r * .92f, r * .36f, Color.WHITE);
        } else if (mirror != null && icons != null) {
            pill(canvas, label, c, c + r * .92f, r * .36f, Color.WHITE);
        }
        if (pairLabel != null) {
            pill(canvas, pairLabel, c - r * .82f, c - r * .82f, r * .36f, 0xFFDCE8E5);
        }
        selection(canvas, c, r, line);
    }

    private void ring(Canvas canvas, float c, float r, int col, float width) {
        ring.setColor(col);
        ring.setStrokeWidth(width);
        canvas.drawCircle(c, c, r, ring);
    }

    private void selection(Canvas canvas, float c, float r, float line) {
        if (controls.isSelected(this)) {
            ring(canvas, c, r + line, Color.WHITE, line * 1.4f);
        }
    }

    private void label(Canvas canvas, String s, float cx, float cy, float px, int col) {
        text.setColor(col);
        text.setTextSize(px);
        canvas.drawText(s, cx, cy - (text.ascent() + text.descent()) / 2, text);
    }

    private void pill(Canvas canvas, String s, float cx, float cy, float px, int col) {
        text.setTextSize(px);
        float w = Math.max(px * 1.25f, text.measureText(s) + px * .6f) / 2, h = px * .62f;
        dst.set(cx - w, cy - h, cx + w, cy + h);
        fill.setColor(0xE60A1112);
        canvas.drawRoundRect(dst, h, h, fill);
        label(canvas, s, cx, cy, px, col);
    }
}
