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
    static final int STICK = 0, KEY = 1, AIMED = 2, ITEM = 3, SETTINGS = 4, LOCK = 6, MENU = 7, ARROWS = 8;
    /** The view is larger than the circle, leaving room for the key label. */
    static final float VIEW_SCALE = 1.3f;

    final String id;
    final int type;
    final char anchor;
    private final float homeX, homeY, homeSize;
    private final int color;
    private final LoaControls controls;

    float x, y, size;
    /** Whether y is kept from the 't'op or the 'b'ottom edge; matters only on tall screens. */
    char vAnchor;
    boolean off;
    private Boolean homeOff;

    String label = "";
    int vk;
    /** A modifier held together with vk, such as Alt, or 0. */
    int mod;
    /** The key currently held down on the PC, or 0. Kept so that release always matches press. */
    int sentKey;
    /** The targeted skill waiting to be confirmed, or 0, and when it was first pressed. */
    int targetKey;
    long targetTime;
    /** Whether this touch has been dragged far enough to aim. */
    boolean aimed;
    /** A second key sent instead when the touch is pushed upward, or 0; the tap keys are kept. */
    private int swipeVk, swipeMod, tapVk, tapMod;
    private boolean swiped;
    private Rect mirror;
    private Drawable icon;

    private int pointer = -1;
    private boolean held, dragged;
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
        this.vAnchor = homeAnchor();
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

    LoaButton withMod(int mod) {
        this.mod = mod;
        return this;
    }

    /** The key and its modifier as one number; plain keys keep their own code. */
    int code() {
        return mod << 8 | vk;
    }

    /** Tapping sends the button's own key; pushing up and letting go sends this one instead. */
    LoaButton swipe(int vk, int mod) {
        swipeVk = vk;
        swipeMod = mod;
        return this;
    }

    /** Puts back the tap keys after a swipe changed them. */
    void restoreKeys() {
        if (swipeVk != 0) {
            vk = tapVk;
            mod = tapMod;
        }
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

    boolean hasMirror() {
        return mirror != null;
    }

    boolean isHeld() {
        return held;
    }

    boolean isSkill() {
        return id.matches("s[1-8]") || id.equals("awk") || id.equals("awake");
    }

    void relabel(String s) {
        if (!s.equals(label)) {
            label = s;
            setContentDescription(s);
            invalidate();
        }
    }

    void resetPlace() {
        if (homeOff == null) {
            homeOff = off;
        }
        x = homeX;
        y = homeY;
        size = homeSize;
        vAnchor = homeAnchor();
        off = homeOff;
    }

    /** The skill cluster on the right stays together at the bottom; elsewhere the nearer edge. */
    char homeAnchor() {
        return anchor == 'r' || y >= .5f ? 'b' : 't';
    }

    // ---- Touch -----------------------------------------------------------------------------

    private float radius() {
        return getWidth() / VIEW_SCALE / 2;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                float c = getWidth() / 2f;
                if (Math.hypot(e.getX() - c, e.getY() - c) > radius() * 1.06f) {
                    // Outside the circle: let the touch reach the game
                    return false;
                }
                pointer = e.getPointerId(0);
                downX = screenX(e, 0);
                downY = screenY(e, 0);
                dragged = false;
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
        if (isToggle()) {
            return;
        }
        held = true;
        if (swipeVk != 0) {
            // Which key to send is known only once the finger goes up or is pushed upward
            swiped = false;
            tapVk = vk;
            tapMod = mod;
            invalidate();
            return;
        }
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
        } else if (held && swipeVk != 0) {
            if (!swiped && -dy > controls.dp(24) && -dy > Math.abs(dx) * 1.2f) {
                swiped = true;
                vk = swipeVk;
                mod = swipeMod;
                controls.press(this);
                invalidate();
            }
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
        } else if (type == MENU) {
            if (!cancelled) {
                controls.toggleMenu(this);
            }
        } else if (type == ARROWS) {
            if (!cancelled) {
                controls.toggleArrows();
            }
        } else if (held) {
            held = false;
            if (type == STICK) {
                knobX = knobY = 0;
                controls.stopMoving();
            } else if (swipeVk != 0 && !swiped) {
                if (!cancelled) {
                    controls.tapButton(this);
                }
            } else if (swipeVk != 0) {
                controls.release(this, cancelled);
                restoreKeys();
            } else {
                controls.release(this, cancelled);
            }
        }
        invalidate();
    }

    void cancelTouch() {
        if (!isToggle()) {
            end(true);
        }
    }

    /** Buttons that change something in the app when let go, instead of holding a key. */
    private boolean isToggle() {
        return type == SETTINGS || type == LOCK || type == MENU || type == ARROWS;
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
            pill(canvas, controls.isTargeted(code()) ? label + " ◎" : label, c, c + r * .92f, r * .36f, Color.WHITE);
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
