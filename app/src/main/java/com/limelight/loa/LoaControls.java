package com.limelight.loa;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.PixelCopy;
import android.view.SurfaceView;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.BuildConfig;
import com.limelight.LimeLog;
import com.limelight.R;
import com.limelight.nvstream.NvConnection;
import com.limelight.nvstream.input.KeyboardPacket;
import com.limelight.nvstream.input.MouseButtonPacket;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Touch controls drawn over the stream. One touch produces one key press; nothing is repeated
 * or pressed on its own, except that a skill aimed by dragging, or marked as
 * targeted, is pressed a second time to confirm it when the finger lifts. Skill pictures are copied out of the video frame that is already on
 * screen. Skill buttons change between the two skill rows only with the switch button.
 */
public class LoaControls {
    /** Icon rectangles below are measured on a 1920x1080 game screen. */
    static final int REF_W = 1920, REF_H = 1080;
    /** The part of the screen that holds every icon we show. */
    static final Rect BAR = new Rect(548, 974, 1220, 1074);
    /** Where the player's character stands on screen. */
    private static final float HERO_X = 0.5f, HERO_Y = 0.47f;
    /** Where untargeted skills land in front of the character, as a fraction of the screen height. */
    private static final float FACE_REACH = 0.22f, AIM_MIN = 0.10f, AIM_MAX = 0.36f;
    /** How far from the character the stick holds the mouse while moving; the player picks one. */
    private static final float[] MOVE_REACHES = {0.08f, 0.12f, 0.16f, 0.22f};
    private static final String[] MOVE_REACH_NAMES = {"짧게", "보통", "길게", "아주 길게"};
    /** Shorter drags are taken as a finger slipping, not as aiming. */
    private static final float AIM_CONFIRM = 0.27f;
    private static final int ICON_REFRESH_MS = 100;
    private static final int TAP_MS = 40;
    private static final String PREFS = "loa_controls", LAYOUT = "layout",
            LAYOUT_VERSION = "layoutVersion", LAYOUT_UNFOLDED = "layoutUnfolded",
            LAYOUT_UNFOLDED_VERSION = "layoutUnfoldedVersion",
            FOLDED_HEIGHT = "foldedHeightDp";
    /** Screens narrower than this, such as an opened Fold, keep their own layout. */
    private static final float WIDE = 1.7f;

    private final Context context;
    private final NvConnection conn;
    private final FrameLayout parent;
    private final SurfaceView stream;
    private final int videoWidth, videoHeight;
    private final SharedPreferences prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<LoaButton> buttons = new ArrayList<>();
    private final ArrayDeque<String> history = new ArrayDeque<>();
    private final LinearLayout toolbar;
    private final HorizontalScrollView toolbarScroll;
    private final LinearLayout menu;
    /**
     * Commands in the menu: name, key hint, icon, then the keys pressed together (modifiers first).
     * One tap sends one command, the same as pressing those keys once on a keyboard.
     */
    private static final Object[][] COMMANDS = {
            {"가방", "I", R.drawable.loa_cmd_bag, new int[]{0x49}},
            {"탈것", "F3", R.drawable.loa_cmd_mount, new int[]{0x72}},
            {"카던·에포나", "Alt+Q", R.drawable.loa_cmd_dungeon, new int[]{0xA4, 0x51}},
            {"지도", "M", R.drawable.loa_cmd_map, new int[]{0x4D}},
            {"겹쳐보기", "Tab", R.drawable.loa_cmd_overlay, new int[]{0x09}},
            {"캐릭터", "P", R.drawable.loa_cmd_character, new int[]{0x50}},
            {"모험가 의뢰", "Alt+A", R.drawable.loa_cmd_request, new int[]{0xA4, 0x41}},
            {"재련", "=", R.drawable.loa_cmd_refine, new int[]{0xBB}},
            {"동료·원정대", "Alt+-", R.drawable.loa_cmd_friends, new int[]{0xA4, 0xBD}},
            {"에포나 의뢰", "Alt+J", R.drawable.loa_cmd_epona, new int[]{0xA4, 0x4A}},
            {"악보", "F2", R.drawable.loa_cmd_song, new int[]{0x71}},
            {"비프로스트", "Alt+W", R.drawable.loa_cmd_bifrost, new int[]{0xA4, 0x57}},
            {"통합거래소", "Ctrl+=", R.drawable.loa_cmd_market, new int[]{0xA2, 0xBB}},
            {LoaControls.QUIT, "Alt+F4", R.drawable.loa_cmd_quit, new int[]{0xA4, 0x73}},
    };
    private static final int MENU_COLUMNS = 5;
    /** Closes the game, so it asks for a second tap first. */
    private static final String QUIT = "게임 종료";
    private static final long QUIT_CONFIRM_MS = 3000;
    private long quitArmedUntil;
    private TextView quitHint;
    private final View.OnLayoutChangeListener layoutListener;

    private boolean visible, buttonsOff, editing, stopped;
    private int moveReach;
    /** Which layout is loaded: null before the screen size is known. */
    private Boolean unfolded;
    /** Touches this close to a button, as a fraction of the screen height, are taken as misses. */
    private static final float MISS_MARGIN = .045f;
    private boolean confirmDrag, moveWithLeft, touchLocked;
    /** Dragging on the game picture moves the mouse pointer, without clicking. */
    private boolean trackpad;
    /** The arrow keys and Space take the place of the usual buttons. */
    private boolean arrowMode;
    /** Where the pointer was last sent, in 1920x1080 coordinates. */
    private float cursorX = REF_W / 2f, cursorY = REF_H / 2f;
    private static final float TRACKPAD_SPEED = 1.4f;
    private static final long TWO_FINGER_TAP_MS = 400;
    private static final long ONE_FINGER_TAP_MS = 250;
    private static final int TAP_SLOP_DP = 10;
    private static final Set<String> ARROW_IDS =
            new HashSet<>(Arrays.asList("up", "down", "left", "right", "sp"));
    /** Buttons kept in arrow key mode as well. */
    private static final Set<String> SHARED_IDS =
            new HashSet<>(Arrays.asList("bag", "esc", "set", "lock", "chat", "map", "arrows"));
    private LoaButton selected;
    /** Key codes of the skills that are aimed first and confirmed on release. */
    private final Set<String> targeted;

    // Movement and aim
    private double facing = -Math.PI / 2;
    private boolean moving;
    private byte heldMoveButton;
    private LoaButton aiming;

    // Icon mirror. PixelCopy writes into "back"; the buttons draw "front".
    private Bitmap front, back;
    private boolean copying;

    public LoaControls(Context context, NvConnection conn, FrameLayout parent, SurfaceView stream,
                       int videoWidth, int videoHeight) {
        this.context = context;
        this.conn = conn;
        this.parent = parent;
        this.stream = stream;
        this.videoWidth = videoWidth;
        this.videoHeight = videoHeight;
        this.prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);

        confirmDrag = prefs.getBoolean("confirmDrag", true);
        trackpad = prefs.getBoolean("trackpad", false);
        arrowMode = prefs.getBoolean("arrowMode", false);
        moveWithLeft = prefs.getBoolean("moveWithLeft", false);
        targeted = new HashSet<>(prefs.getStringSet("targeted", new HashSet<>()));
        touchLocked = prefs.getBoolean("touchLocked", true);
        moveReach = Math.max(0, Math.min(MOVE_REACHES.length - 1, prefs.getInt("moveReach", 1)));

        addDefaults();
        parent.addView(new Guard(context), new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        for (LoaButton b : buttons) {
            parent.addView(b, new FrameLayout.LayoutParams(1, 1));
        }

        toolbar = new LinearLayout(context);
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        toolbar.setVisibility(View.GONE);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = dp(6);
        // Narrow phones can swipe to the last buttons
        toolbarScroll = new HorizontalScrollView(context);
        toolbarScroll.setHorizontalScrollBarEnabled(false);
        toolbarScroll.addView(toolbar);
        parent.addView(toolbarScroll, lp);

        menu = buildMenu();
        parent.addView(menu, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        layoutListener = (v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) {
                handler.post(this::place);
            }
        };
        parent.addOnLayoutChangeListener(layoutListener);
        place();
    }

    // ---- Buttons ---------------------------------------------------------------------------

    private void addDefaults() {
        Map<String, Layout.Spot> home = Layout.defaults();
        add(home, "stick", LoaButton.STICK, 0xFFFFFFFF);
        add(home, "atk", LoaButton.AIMED, 0xFFC9A25A).key("C", 0x43).icon(R.drawable.loa_atk);

        String keys = "QWERASDF";
        int[] iconX = {705, 752, 799, 846, 727, 773, 820, 868};
        for (int i = 0; i < 8; i++) {
            add(home, "s" + (i + 1), LoaButton.AIMED, 0xFFE6D3A3)
                    .key(keys.substring(i, i + 1), keys.charAt(i)).mirror(iconX[i], i < 4 ? 1000 : 1047, 42);
        }

        add(home, "dodge", LoaButton.AIMED, 0xFF8FA3B5).key("Space", 0x20).icon(R.drawable.loa_dodge);
        add(home, "act", LoaButton.KEY, 0xFF8FA3B5).key("G", 0x47).icon(R.drawable.loa_act);
        add(home, "awk", LoaButton.AIMED, 0xFF6FC3FF).key("Caps", 0x14).mirror(650, 1024, 44);
        // Tap for the hyper awakening (Alt+V), push up for the awakening (V); one key each time
        add(home, "awake", LoaButton.AIMED, 0xFFA45CFF).key("Alt+V ↑V", 0x56).withMod(0xA4)
                .swipe(0x56, 0).mirror(580, 1024, 48);
        add(home, "f5", LoaButton.KEY, 0xFFB4C6C3).key("F5", 0x74);

        int[] itemX = {1051, 1097, 1144, 1191};
        for (int i = 0; i < 4; i++) {
            add(home, "i" + (i + 1), LoaButton.ITEM, 0xFFE6D3A3)
                    .key("" + (i + 1), '1' + i).mirror(itemX[i], 1047, 42);
        }

        add(home, "z", LoaButton.KEY, 0xFFFFB03C).key("Z", 0x5A).icon(R.drawable.loa_z);
        add(home, "x", LoaButton.KEY, 0xFFFFB03C).key("X", 0x58).icon(R.drawable.loa_x);
        // Kept as "bag" so that the place the player gave it survives
        add(home, "bag", LoaButton.MENU, 0xFFB4C6C3).icon(R.drawable.loa_menu);
        buttons.get(buttons.size() - 1).relabel("메뉴");
        add(home, "esc", LoaButton.KEY, 0xFFB4C6C3).key("Esc", 0x1B).icon(R.drawable.loa_esc);
        add(home, "chat", LoaButton.KEY, 0xFFB4C6C3).key("Enter", 0x0D).icon(R.drawable.loa_chat);
        add(home, "map", LoaButton.KEY, 0xFFB4C6C3).key("M", 0x4D).icon(R.drawable.loa_map);
        add(home, "set", LoaButton.SETTINGS, 0xFF4FE0CF).icon(R.drawable.loa_set);
        add(home, "lock", LoaButton.LOCK, 0xFF4FE0CF);
        add(home, "arrows", LoaButton.ARROWS, 0xFF4FE0CF).icon(R.drawable.loa_arrows);
        add(home, "up", LoaButton.KEY, 0xFFE6D3A3).key("↑", 0x26);
        add(home, "down", LoaButton.KEY, 0xFFE6D3A3).key("↓", 0x28);
        add(home, "left", LoaButton.KEY, 0xFFE6D3A3).key("←", 0x25);
        add(home, "right", LoaButton.KEY, 0xFFE6D3A3).key("→", 0x27);
        add(home, "sp", LoaButton.KEY, 0xFF8FA3B5).key("Space", 0x20).icon(R.drawable.loa_dodge);
        showArrowLabel();
        showLock();
    }

    private LoaButton add(Map<String, Layout.Spot> home, String id, int type, int color) {
        Layout.Spot p = home.get(id);
        LoaButton b = new LoaButton(this, id, type, p.anchor, p.x, p.y, p.size, color);
        b.off = p.off;
        buttons.add(b);
        return b;
    }

    // ---- Touch lock ---------------------------------------------------------------------

    void toggleLock() {
        touchLocked = !touchLocked;
        prefs.edit().putBoolean("touchLocked", touchLocked).apply();
        showLock();
    }

    private void showLock() {
        for (LoaButton b : buttons) {
            if (b.type == LoaButton.LOCK) {
                b.icon(touchLocked ? R.drawable.loa_locked : R.drawable.loa_unlocked);
                b.relabel(touchLocked ? "터치 잠금" : "터치 켜짐");
            }
        }
    }

    /**
     * Lies between the buttons and the video. It keeps touches from clicking in the game while the
     * screen is locked, and always when they land just beside a button.
     */
    private class Guard extends View {
        Guard(Context context) {
            super(context);
        }

        /** Whether this touch drives the pointer, and where the finger was last seen. */
        private boolean pad;
        private float lastX, lastY;
        /** The finger that moves the pointer. */
        private int padPointer;
        /** A second finger came down during this touch: a right click if it ends soon. */
        private boolean twoFingers;
        private long secondDownTime;
        /** When the first finger came down and how far it has wandered, for a one-finger tap. */
        private long downTime;
        private float wander;

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() != MotionEvent.ACTION_DOWN) {
                if (pad) {
                    padTouch(e);
                }
                return true;
            }
            pad = false;
            if (!visible || buttonsOff) {
                return false;
            }
            if (touchLocked || editing) {
                return true;
            }
            float u = unit();
            for (LoaButton b : buttons) {
                if (isOnScreen(b) && Math.hypot(e.getX() - centerX(b), e.getY() - centerY(b))
                        < (b.size / 2 + MISS_MARGIN) * u) {
                    return true;
                }
            }
            if (trackpad) {
                pad = true;
                twoFingers = false;
                downTime = e.getEventTime();
                wander = 0;
                padPointer = e.getPointerId(0);
                lastX = e.getX();
                lastY = e.getY();
                return true;
            }
            return false;
        }

        private void padTouch(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_POINTER_DOWN:
                    if (e.getPointerCount() == 2) {
                        twoFingers = true;
                        secondDownTime = e.getEventTime();
                    }
                    break;
                case MotionEvent.ACTION_MOVE: {
                    // Only one finger moves the pointer, and not while two are down
                    int i = e.findPointerIndex(padPointer);
                    if (i >= 0) {
                        if (e.getPointerCount() == 1 && !twoFingers) {
                            padMove(e.getX(i) - lastX, e.getY(i) - lastY);
                        }
                        wander += (float) Math.hypot(e.getX(i) - lastX, e.getY(i) - lastY);
                        lastX = e.getX(i);
                        lastY = e.getY(i);
                    }
                    break;
                }
                case MotionEvent.ACTION_POINTER_UP:
                    if (e.getPointerId(e.getActionIndex()) == padPointer) {
                        int other = e.getActionIndex() == 0 ? 1 : 0;
                        padPointer = e.getPointerId(other);
                        lastX = e.getX(other);
                        lastY = e.getY(other);
                    }
                    break;
                case MotionEvent.ACTION_UP:
                    if (twoFingers && e.getEventTime() - secondDownTime < TWO_FINGER_TAP_MS) {
                        // Two-finger tap: right click where the pointer is
                        conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_RIGHT);
                        handler.postDelayed(() -> conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_RIGHT), TAP_MS);
                    } else if (!twoFingers && e.getEventTime() - downTime < ONE_FINGER_TAP_MS
                            && wander < dp(TAP_SLOP_DP)) {
                        // One-finger tap: left click where the pointer is
                        conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_LEFT);
                        handler.postDelayed(() -> conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_LEFT), TAP_MS);
                    }
                    pad = false;
                    break;
                case MotionEvent.ACTION_CANCEL:
                    pad = false;
                    break;
            }
        }
    }

    private boolean isUnfolded() {
        return parent.getWidth() < WIDE * parent.getHeight();
    }

    /**
     * The length that positions and sizes are measured in. On a phone it is the screen height; on
     * a tall screen such as an opened Fold it is the height of the folded screen, so that buttons
     * keep the size of a finger instead of growing with the screen.
     */
    float unit() {
        float h = parent.getHeight(), w = parent.getWidth();
        if (unfolded == null || !unfolded) {
            // Short wide phones narrow the unit so the two sides of the layout do not meet
            return Math.min(h, w / 2.1f);
        }
        float folded = prefs.getFloat(FOLDED_HEIGHT, 0) * context.getResources().getDisplayMetrics().density;
        return Math.min(Math.min(h, w / 2.2f), folded > 0 ? folded : Float.MAX_VALUE);
    }

    /** Positions are measured from the button's own edge, in {@link #unit()}s. */
    float centerX(LoaButton b) {
        float u = unit(), w = parent.getWidth();
        return b.anchor == 'l' ? b.x * u : b.anchor == 'r' ? w - b.x * u : w / 2 + b.x * u;
    }

    /** Top buttons stay near the top and bottom buttons near the bottom on a tall screen. */
    float centerY(LoaButton b) {
        float u = unit();
        return b.vAnchor == 't' ? b.y * u : parent.getHeight() - (1 - b.y) * u;
    }

    private void place() {
        int h = parent.getHeight();
        if (h == 0) {
            return;
        }
        boolean nowUnfolded = isUnfolded();
        if (!nowUnfolded) {
            float dp = h / context.getResources().getDisplayMetrics().density;
            if (Math.abs(prefs.getFloat(FOLDED_HEIGHT, 0) - dp) > 1) {
                prefs.edit().putFloat(FOLDED_HEIGHT, dp).apply();
            }
        }
        if (unfolded == null || unfolded != nowUnfolded) {
            unfolded = nowUnfolded;
            // Undo belongs to the layout it was made in
            history.clear();
            loadLayout();
            if (editing) {
                showToolbar();
            }
        }
        float u = unit();
        for (LoaButton b : buttons) {
            int size = Math.round(b.size * u * LoaButton.VIEW_SCALE);
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) b.getLayoutParams();
            lp.width = lp.height = size;
            lp.gravity = Gravity.TOP | Gravity.LEFT;
            lp.leftMargin = Math.round(centerX(b) - size / 2f);
            lp.topMargin = Math.round(centerY(b) - size / 2f);
            // Buttons near an edge may extend past it
            lp.rightMargin = lp.bottomMargin = -size;
            b.setLayoutParams(lp);
            boolean show = visible && (b.type == LoaButton.SETTINGS || !buttonsOff) && (!b.off || editing)
                    && inMode(b);
            b.setVisibility(show ? View.VISIBLE : View.GONE);
            b.setAlpha(b.off ? .35f : 1f);
            b.invalidate();
        }
    }

    /** Whether the button belongs to the current mode: arrow keys, or the usual buttons. */
    private boolean inMode(LoaButton b) {
        return SHARED_IDS.contains(b.id) || ARROW_IDS.contains(b.id) == arrowMode;
    }

    private boolean isOnScreen(LoaButton b) {
        return !b.off && inMode(b);
    }

    void toggleArrows() {
        releaseAll();
        arrowMode = !arrowMode;
        prefs.edit().putBoolean("arrowMode", arrowMode).apply();
        showArrowLabel();
        place();
    }

    private void showArrowLabel() {
        for (LoaButton b : buttons) {
            if (b.type == LoaButton.ARROWS) {
                b.relabel(arrowMode ? "스킬" : "방향키");
            }
        }
    }

    /** Moves the pointer by a finger's drag on the game picture. */
    private void padMove(float dx, float dy) {
        float k = TRACKPAD_SPEED * REF_W / Math.max(1, parent.getWidth());
        sendCursor(cursorX + dx * k, cursorY + dy * k);
    }

    private void sendCursor(float x, float y) {
        cursorX = Math.max(0, Math.min(REF_W - 1, x));
        cursorY = Math.max(0, Math.min(REF_H - 1, y));
        conn.sendMousePosition((short) Math.round(cursorX), (short) Math.round(cursorY), (short) REF_W, (short) REF_H);
    }

    boolean isEditing() {
        return editing;
    }

    boolean isSelected(LoaButton b) {
        return editing && b == selected;
    }

    Bitmap icons() {
        return front;
    }

    // ---- Input -----------------------------------------------------------------------------

    private void key(int vk, boolean down) {
        conn.sendKeyboardInput((short) (0x8000 | vk),
                down ? KeyboardPacket.KEY_DOWN : KeyboardPacket.KEY_UP, (byte) 0, (byte) 0);
    }

    /**
     * Asks Sunshine to leave the mouse pointer out of the video, or to put it back. Sunshine only
     * offers this as a toggle, and remembers it until it restarts.
     */
    private void toggleCursor() {
        releaseAll();
        int[] modifiers = {0xA2, 0xA4, 0xA0}; // Ctrl, Alt, Shift
        for (int vk : modifiers) {
            key(vk, true);
        }
        key('N', true);
        key('N', false);
        for (int i = modifiers.length - 1; i >= 0; i--) {
            key(modifiers[i], false);
        }
    }

    private void pointAt(double angle, float reach) {
        sendCursor(HERO_X * REF_W + (float) Math.cos(angle) * reach * REF_H,
                HERO_Y * REF_H + (float) Math.sin(angle) * reach * REF_H);
    }

    void move(double angle) {
        facing = angle;
        if (aiming == null) {
            pointAt(angle, MOVE_REACHES[moveReach]);
        }
        if (!moving) {
            moving = true;
            heldMoveButton = moveWithLeft ? MouseButtonPacket.BUTTON_LEFT : MouseButtonPacket.BUTTON_RIGHT;
            conn.sendMouseButtonDown(heldMoveButton);
        }
    }

    void stopMoving() {
        if (moving) {
            moving = false;
            conn.sendMouseButtonUp(heldMoveButton);
        }
    }

    void press(LoaButton b) {
        // With the trackpad on, a skill goes where the player put the pointer
        if (b.type == LoaButton.AIMED && aiming == null && !moving && !trackpad) {
            pointAt(facing, FACE_REACH);
        }
        b.aimed = false;
        if (b.mod != 0) {
            key(b.mod, true);
        }
        if (isTargeted(b.code())) {
            // The first press makes the game show the target area; release() confirms it
            b.targetKey = b.vk;
            b.targetTime = SystemClock.uptimeMillis();
            tap(b.vk, 0);
        } else {
            b.sentKey = b.vk;
            key(b.sentKey, true);
        }
    }

    /** @param pull how far the finger was dragged, 0 to 1 */
    void aim(LoaButton b, double angle, float pull) {
        aiming = b;
        b.aimed |= pull > AIM_CONFIRM;
        pointAt(angle, AIM_MIN + (AIM_MAX - AIM_MIN) * pull);
    }

    void release(LoaButton b, boolean cancelled) {
        long wait = 0;
        // When the last key of this touch comes up
        long done = 0;
        if (b.targetKey != 0) {
            if (!cancelled) {
                // After a quick tap, leave the game time to see the first press end
                wait = Math.max(0, b.targetTime + 2 * TAP_MS - SystemClock.uptimeMillis());
                tap(b.targetKey, wait);
                done = wait + TAP_MS;
            }
            b.targetKey = 0;
        } else if (b.sentKey != 0) {
            key(b.sentKey, false);
            if (confirmDrag && b.aimed && b.isSkill() && !cancelled) {
                wait = TAP_MS;
                tap(b.sentKey, wait);
                done = wait + TAP_MS;
            }
            b.sentKey = 0;
        }
        if (b.mod != 0) {
            // The modifier stays down until the confirming press is over
            int mod = b.mod;
            if (done == 0) {
                key(mod, false);
            } else {
                handler.postDelayed(() -> key(mod, false), done + 5);
            }
        }
        if (aiming == b) {
            // Let the key press land where it was aimed before the stick takes the cursor back
            handler.postDelayed(() -> {
                if (aiming == b && !b.isHeld()) {
                    aiming = null;
                    if (moving) {
                        pointAt(facing, MOVE_REACHES[moveReach]);
                    }
                }
            }, wait + TAP_MS);
        }
    }

    /** A whole press and release of the button's tap keys, for buttons that wait for the finger. */
    void tapButton(LoaButton b) {
        press(b);
        handler.postDelayed(() -> {
            release(b, false);
            b.restoreKeys();
        }, TAP_MS);
    }

    private void tap(int vk, long wait) {
        if (wait > 0) {
            handler.postDelayed(() -> key(vk, true), wait);
        } else {
            key(vk, true);
        }
        handler.postDelayed(() -> key(vk, false), wait + TAP_MS);
    }

    /** Targeted skills need a second press in the game to confirm where they land. */
    boolean isTargeted(int vk) {
        return targeted.contains(String.valueOf(vk));
    }

    private void toggleTargeted(int vk) {
        String id = String.valueOf(vk);
        if (!targeted.remove(id)) {
            targeted.add(id);
        }
        // SharedPreferences must be given its own copy
        prefs.edit().putStringSet("targeted", new HashSet<>(targeted)).apply();
        showToolbar();
    }

    private void targetTool(String label, int vk) {
        tool(label + (isTargeted(vk) ? " 타겟: 켜짐" : " 타겟: 꺼짐"), () -> toggleTargeted(vk));
    }

    // ---- Command menu ------------------------------------------------------------------------

    /** A dark panel with gold icons in a grid, each named underneath. */
    private LinearLayout buildMenu() {
        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setVisibility(View.GONE);
        panel.setPadding(dp(8), dp(8), dp(8), dp(4));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF0141A1C);
        bg.setStroke(dp(1), 0xFF7A6640);
        bg.setCornerRadius(dp(14));
        panel.setBackground(bg);
        LinearLayout row = null;
        for (int i = 0; i < COMMANDS.length; i++) {
            if (i % MENU_COLUMNS == 0) {
                row = new LinearLayout(context);
                row.setOrientation(LinearLayout.HORIZONTAL);
                panel.addView(row);
            }
            Object[] c = COMMANDS[i];
            int[] keys = (int[]) c[3];
            boolean quit = QUIT.equals(c[0]);
            View cell = menuCell((String) c[0], (String) c[1], (Integer) c[2], () -> {
                if (quit && SystemClock.uptimeMillis() > quitArmedUntil) {
                    // First tap only arms it
                    quitArmedUntil = SystemClock.uptimeMillis() + QUIT_CONFIRM_MS;
                    quitHint.setText("한 번 더");
                    quitHint.setTextColor(0xFFFF7A6B);
                    handler.postDelayed(this::disarmQuit, QUIT_CONFIRM_MS);
                    return;
                }
                closeMenu();
                command(keys);
            });
            if (quit) {
                quitHint = (TextView) ((LinearLayout) cell).getChildAt(2);
            }
            row.addView(cell, new LinearLayout.LayoutParams(dp(76), LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        return panel;
    }

    private View menuCell(String name, String hint, int icon, Runnable action) {
        LinearLayout cell = new LinearLayout(context);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(dp(2), dp(6), dp(2), dp(6));

        ImageView image = new ImageView(context);
        image.setImageResource(icon);
        GradientDrawable disc = new GradientDrawable();
        disc.setShape(GradientDrawable.OVAL);
        disc.setColor(0xFF20292B);
        disc.setStroke(dp(1), 0xFF5C4D33);
        image.setBackground(disc);
        image.setPadding(dp(9), dp(9), dp(9), dp(9));
        cell.addView(image, new LinearLayout.LayoutParams(dp(48), dp(48)));

        TextView label = new TextView(context);
        label.setText(name);
        label.setTextColor(0xFFF2E6CC);
        label.setTextSize(12);
        label.setGravity(Gravity.CENTER);
        label.setSingleLine(true);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        llp.topMargin = dp(4);
        cell.addView(label, llp);

        TextView key = new TextView(context);
        key.setText(hint);
        key.setTextColor(0xFF9C8F78);
        key.setTextSize(10);
        cell.addView(key);

        cell.setOnTouchListener((v, e) -> {
            // Dims while pressed, like a button
            int a = e.getActionMasked();
            v.setAlpha(a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE ? .55f : 1f);
            return false;
        });
        cell.setOnClickListener(v -> action.run());
        return cell;
    }

    void toggleMenu(LoaButton b) {
        if (menu.getVisibility() == View.VISIBLE) {
            closeMenu();
            return;
        }
        // Opens below the button, or above it when the button is low on the screen
        float r = b.size * unit() / 2;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) menu.getLayoutParams();
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.leftMargin = Math.max(dp(4), Math.round(centerX(b) - r));
        boolean below = centerY(b) < parent.getHeight() / 2f;
        if (below) {
            lp.gravity = Gravity.TOP | Gravity.LEFT;
            lp.topMargin = Math.round(centerY(b) + r * 1.25f);
            lp.bottomMargin = 0;
        } else {
            lp.gravity = Gravity.BOTTOM | Gravity.LEFT;
            lp.bottomMargin = Math.round(parent.getHeight() - centerY(b) + r * 1.25f);
            lp.topMargin = 0;
        }
        menu.setLayoutParams(lp);
        menu.setVisibility(View.VISIBLE);
        menu.bringToFront();
    }

    private void closeMenu() {
        menu.setVisibility(View.GONE);
        quitArmedUntil = 0;
        disarmQuit();
    }

    private void disarmQuit() {
        if (quitHint != null && SystemClock.uptimeMillis() > quitArmedUntil) {
            quitHint.setText("Alt+F4");
            quitHint.setTextColor(0xFF9C8F78);
        }
    }

    private void command(int[] keys) {
        for (int vk : keys) {
            key(vk, true);
        }
        handler.postDelayed(() -> {
            for (int i = keys.length - 1; i >= 0; i--) {
                key(keys[i], false);
            }
        }, TAP_MS);
    }

    private void releaseAll() {
        closeMenu();
        for (LoaButton b : buttons) {
            b.cancelTouch();
        }
        stopMoving();
        aiming = null;
    }

    // ---- Skill pictures --------------------------------------------------------------------

    private final Runnable copyIcons = new Runnable() {
        @Override
        public void run() {
            if (!visible || buttonsOff || stopped || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
                return;
            }
            handler.postDelayed(this, ICON_REFRESH_MS);
            if (copying || !stream.getHolder().getSurface().isValid()) {
                return;
            }
            Rect src = new Rect(BAR.left * videoWidth / REF_W, BAR.top * videoHeight / REF_H,
                    BAR.right * videoWidth / REF_W, BAR.bottom * videoHeight / REF_H);
            if (back == null) {
                back = Bitmap.createBitmap(src.width(), src.height(), Bitmap.Config.ARGB_8888);
            }
            copying = true;
            try {
                PixelCopy.request(stream, src, back, result -> {
                    copying = false;
                    if (result == PixelCopy.SUCCESS && !stopped) {
                        Bitmap done = back;
                        back = front;
                        front = done;
                        for (LoaButton b : buttons) {
                            if (b.hasMirror()) {
                                b.invalidate();
                            }
                        }
                    }
                }, handler);
            } catch (IllegalArgumentException e) {
                // The surface went away between the check and the request
                copying = false;
                LimeLog.warning("Skill picture copy failed: " + e.getMessage());
            }
        }
    };

    // ---- Settings and layout editing -------------------------------------------------------

    void toggleSettings() {
        if (buttonsOff) {
            setButtonsOff(false);
        } else if (toolbar.getVisibility() == View.VISIBLE) {
            closeToolbar();
        } else {
            showToolbar();
        }
    }

    private void closeToolbar() {
        editing = false;
        selected = null;
        toolbar.setVisibility(View.GONE);
        place();
    }

    private void setButtonsOff(boolean off) {
        releaseAll();
        buttonsOff = off;
        closeToolbar();
        restartIcons();
    }

    private void showToolbar() {
        toolbar.removeAllViews();
        if (editing) {
            if (selected != null && (selected.isSkill() || selected.type == LoaButton.ITEM)) {
                targetTool(selected.label, selected.code());
            }
            tool("작게", () -> resize(-.012f));
            tool("크게", () -> resize(.012f));
            tool(selected != null && selected.off ? "보이기" : "숨기기", () -> {
                if (selected != null && selected.type != LoaButton.SETTINGS
                        && selected.type != LoaButton.LOCK && selected.type != LoaButton.MENU) {
                    remember();
                    selected.off = !selected.off;
                    save();
                    showToolbar();
                }
            });
            tool("되돌리기", () -> {
                if (!history.isEmpty()) {
                    applyLayout(history.pop());
                    save();
                }
            });
            tool("초기화", () -> {
                remember();
                applyLayout(null);
                save();
            });
            tool("완료", this::closeToolbar);
        } else {
            tool(confirmDrag ? "드래그 후 떼면: 시전" : "드래그 후 떼면: 그대로", () -> {
                confirmDrag = !confirmDrag;
                prefs.edit().putBoolean("confirmDrag", confirmDrag).apply();
                showToolbar();
            });
            tool(moveWithLeft ? "이동: 왼쪽 클릭" : "이동: 오른쪽 클릭", () -> {
                moveWithLeft = !moveWithLeft;
                prefs.edit().putBoolean("moveWithLeft", moveWithLeft).apply();
                showToolbar();
            });
            tool("이동 거리: " + MOVE_REACH_NAMES[moveReach], () -> {
                moveReach = (moveReach + 1) % MOVE_REACHES.length;
                prefs.edit().putInt("moveReach", moveReach).apply();
                if (moving && aiming == null) {
                    pointAt(facing, MOVE_REACHES[moveReach]);
                }
                showToolbar();
            });
            tool(trackpad ? "화면 트랙패드: 켜짐" : "화면 트랙패드: 꺼짐", () -> {
                trackpad = !trackpad;
                prefs.edit().putBoolean("trackpad", trackpad).apply();
                showToolbar();
            });
            tool(arrowMode ? "방향키 모드: 켜짐" : "방향키 모드: 꺼짐", () -> {
                toggleArrows();
                showToolbar();
            });
            tool("마우스 숨김/표시", this::toggleCursor);
            tool("배치 편집", () -> {
                releaseAll();
                editing = true;
                showToolbar();
            });
            tool("버튼 끄기", () -> setButtonsOff(true));
            tool("닫기 (v" + BuildConfig.VERSION_NAME + ")", this::closeToolbar);
        }
        toolbar.setVisibility(View.VISIBLE);
        toolbarScroll.bringToFront();
        place();
    }

    private void tool(String label, Runnable action) {
        TextView t = toolView(label, action);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(3), 0, dp(3), 0);
        toolbar.addView(t, lp);
    }

    private TextView toolView(String label, Runnable action) {
        TextView t = new TextView(context);
        t.setText(label);
        t.setTextColor(Color.WHITE);
        t.setTextSize(13);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(44));
        t.setMinWidth(dp(48));
        t.setPadding(dp(10), 0, dp(10), 0);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF021383B);
        bg.setCornerRadius(dp(10));
        t.setBackground(bg);
        t.setOnClickListener(v -> action.run());
        return t;
    }

    void select(LoaButton b) {
        selected = b;
        showToolbar();
    }

    /** Saves the layout so the next change can be undone. */
    void remember() {
        history.push(layoutJson());
    }

    void dragTo(LoaButton b, float cx, float cy) {
        float h = parent.getHeight(), w = parent.getWidth(), u = unit(), r = b.size * u / 2;
        cx = Math.max(r, Math.min(w - r, cx));
        cy = Math.max(r, Math.min(h - r, cy));
        b.x = b.anchor == 'l' ? cx / u : b.anchor == 'r' ? (w - cx) / u : (cx - w / 2) / u;
        b.vAnchor = b.anchor == 'r' || cy >= h / 2 ? 'b' : 't';
        b.y = b.vAnchor == 't' ? cy / u : 1 - (h - cy) / u;
        place();
    }

    private void resize(float by) {
        if (selected != null) {
            remember();
            selected.size = Math.max(.08f, Math.min(.55f, selected.size + by));
            save();
        }
    }

    void save() {
        if (unfolded != null && unfolded) {
            prefs.edit().putString(LAYOUT_UNFOLDED, layoutJson())
                    .putInt(LAYOUT_UNFOLDED_VERSION, Layout.VERSION).apply();
        } else {
            prefs.edit().putString(LAYOUT, layoutJson()).putInt(LAYOUT_VERSION, Layout.VERSION).apply();
        }
        place();
    }

    private String layoutJson() {
        JSONArray all = new JSONArray();
        try {
            for (LoaButton b : buttons) {
                all.put(new JSONObject().put("id", b.id).put("x", b.x).put("y", b.y)
                        .put("s", b.size).put("v", String.valueOf(b.vAnchor)).put("off", b.off));
            }
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        return all.toString();
    }

    private void loadLayout() {
        if (unfolded) {
            // An opened-screen layout from before the right side changed starts again
            String own = prefs.getInt(LAYOUT_UNFOLDED_VERSION, 3) >= Layout.VERSION
                    ? prefs.getString(LAYOUT_UNFOLDED, null) : null;
            if (own == null && prefs.getInt(LAYOUT_VERSION, 1) >= Layout.VERSION) {
                // The first time the screen is opened, start from the folded arrangement
                own = prefs.getString(LAYOUT, null);
            }
            applyLayout(own);
            return;
        }
        String json = prefs.getString(LAYOUT, null);
        applyLayout(json);
        if (json == null || prefs.getInt(LAYOUT_VERSION, 1) >= Layout.VERSION) {
            return;
        }
        Map<String, Layout.Spot> saved = new HashMap<>();
        for (LoaButton b : buttons) {
            // Buttons that are new in this version have no saved place
            if (json.contains("\"" + b.id + "\"")) {
                saved.put(b.id, new Layout.Spot(b.anchor, b.x, b.y, b.size, b.off));
            }
        }
        if (saved.isEmpty()) {
            return;
        }
        // Undo in the layout editor brings the old arrangement back
        history.push(json);
        Map<String, Layout.Spot> now = Layout.upgrade(saved);
        for (LoaButton b : buttons) {
            Layout.Spot p = now.get(b.id);
            b.x = p.x;
            b.y = p.y;
            b.vAnchor = b.homeAnchor();
            b.size = p.size;
            b.off = p.off;
        }
        prefs.edit().putString(LAYOUT, layoutJson()).putInt(LAYOUT_VERSION, Layout.VERSION).apply();
    }

    /** Applies a saved layout, or the defaults when it is null. */
    private void applyLayout(String json) {
        for (LoaButton b : buttons) {
            b.resetPlace();
        }
        if (json == null) {
            return;
        }
        try {
            JSONArray all = new JSONArray(json);
            for (int i = 0; i < all.length(); i++) {
                JSONObject o = all.getJSONObject(i);
                for (LoaButton b : buttons) {
                    if (b.id.equals(o.getString("id"))) {
                        b.x = (float) o.getDouble("x");
                        b.y = (float) o.getDouble("y");
                        b.size = (float) o.getDouble("s");
                        b.off = o.getBoolean("off");
                        String v = o.optString("v", "");
                        b.vAnchor = v.isEmpty() ? b.homeAnchor() : v.charAt(0);
                    }
                }
            }
        } catch (JSONException e) {
            LimeLog.warning("Ignoring unreadable control layout: " + e.getMessage());
            for (LoaButton b : buttons) {
                b.resetPlace();
            }
        }
    }

    // ---- Lifecycle -------------------------------------------------------------------------

    private void restartIcons() {
        handler.removeCallbacks(copyIcons);
        handler.post(copyIcons);
    }

    public void show() {
        visible = true;
        place();
        restartIcons();
    }

    public void hide() {
        releaseAll();
        visible = false;
        closeToolbar();
    }

    public void stop() {
        if (stopped) {
            return;
        }
        hide();
        stopped = true;
        handler.removeCallbacks(copyIcons);
        parent.removeOnLayoutChangeListener(layoutListener);
    }

    int dp(int v) {
        return Math.round(v * context.getResources().getDisplayMetrics().density);
    }

    Context context() {
        return context;
    }
}
