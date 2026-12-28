package com.limelight.loa;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Where each button sits. Positions and sizes are fractions of the screen height, with x measured
 * from the button's own edge: 'l'eft, 'r'ight, or 'c'entre. Kept free of Android classes so that
 * it can be checked on a PC.
 */
class Layout {
    /** Raise when buttons are added or moved, and teach {@link #upgrade} about the change. */
    static final int VERSION = 4;

    static class Spot {
        char anchor;
        float x, y, size;
        boolean off;

        Spot(char anchor, float x, float y, float size, boolean off) {
            this.anchor = anchor;
            this.x = x;
            this.y = y;
            this.size = size;
            this.off = off;
        }

        /** Free space between the two circles; negative when they overlap. */
        float gap(Spot o) {
            return (float) Math.hypot(x - o.x, y - o.y) - (size + o.size) / 2;
        }
    }

    private static final String[] ITEMS = {"i1", "i2", "i3", "i4"};
    private static final float HUB_X = .30f, HUB_Y = .78f;

    static Map<String, Spot> defaults() {
        Map<String, Spot> m = new LinkedHashMap<>();
        m.put("stick", new Spot('l', .33f, .72f, .32f, false));
        // Space sits in the middle with ASDF around it and QWER around those
        m.put("dodge", new Spot('r', HUB_X, HUB_Y, .17f, false));
        int[] inner = {200, 153, 106, 59}, outer = {190, 163, 136, 109};
        for (int i = 0; i < 4; i++) {
            m.put("s" + (i + 5), around(inner[i], .25f, .17f));
            m.put("s" + (i + 1), around(outer[i], .44f, .15f));
        }
        // 1 at the bottom, 4 at the top
        for (int i = 0; i < 4; i++) {
            m.put(ITEMS[i], around(191 - 14 * i, .60f, .105f));
        }
        m.put("atk", new Spot('r', .62f, .30f, .11f, false));
        m.put("act", new Spot('r', .12f, .90f, .11f, false));
        m.put("awk", new Spot('r', .11f, .385f, .16f, false));
        m.put("awake", new Spot('r', .27f, .27f, .15f, false));
        m.put("f5", new Spot('r', .44f, .20f, .12f, false));
        m.put("z", new Spot('c', -.36f, .80f, .10f, false));
        m.put("x", new Spot('c', .06f, .80f, .10f, false));
        m.put("bag", new Spot('l', .10f, .10f, .11f, false));
        m.put("esc", new Spot('l', .24f, .10f, .11f, false));
        m.put("chat", new Spot('l', .10f, .92f, .10f, false));
        m.put("set", new Spot('l', .38f, .10f, .11f, false));
        m.put("lock", new Spot('l', .52f, .10f, .11f, false));
        m.put("map", new Spot('l', .66f, .10f, .11f, true));
        m.put("arrows", new Spot('l', .80f, .10f, .11f, false));
        // Shown instead of the usual buttons in arrow key mode
        m.put("up", new Spot('l', .33f, .54f, .16f, false));
        m.put("down", new Spot('l', .33f, .90f, .16f, false));
        m.put("left", new Spot('l', .15f, .72f, .16f, false));
        m.put("right", new Spot('l', .51f, .72f, .16f, false));
        m.put("sp", new Spot('r', .30f, .72f, .26f, false));
        return m;
    }

    private static Spot around(double degrees, float reach, float size) {
        double a = Math.toRadians(degrees);
        return new Spot('r', (float) (HUB_X - reach * Math.cos(a)), (float) (HUB_Y - reach * Math.sin(a)),
                size, false);
    }

    /**
     * Brings an older layout up to date. The right side was redesigned, so it takes the new
     * places; buttons on the left and in the centre stay where the player put them.
     */
    static Map<String, Spot> upgrade(Map<String, Spot> saved) {
        Map<String, Spot> now = defaults();
        for (Map.Entry<String, Spot> e : saved.entrySet()) {
            Spot s = e.getValue(), home = now.get(e.getKey());
            // The unused map button moved over to make room for the touch lock
            if (home != null && home.anchor != 'r' && !(e.getKey().equals("map") && s.off)) {
                now.put(e.getKey(), s);
            }
        }
        now.put("lock", free(now, "lock"));
        return now;
    }

    /** The button's own spot if nothing is there, or else the nearest free one. */
    private static Spot free(Map<String, Spot> all, String id) {
        Spot want = all.get(id), best = want;
        double nearest = Double.MAX_VALUE;
        if (isFree(all, id, want)) {
            return want;
        }
        for (float x = .06f; x < .95f; x += .02f) {
            for (float y = .06f; y < .95f; y += .02f) {
                Spot s = new Spot(want.anchor, x, y, want.size, false);
                double d = Math.hypot(x - want.x, y - want.y);
                if (d < nearest && isFree(all, id, s)) {
                    nearest = d;
                    best = s;
                }
            }
        }
        return best;
    }

    private static boolean isFree(Map<String, Spot> all, String id, Spot at) {
        for (Map.Entry<String, Spot> e : all.entrySet()) {
            Spot o = e.getValue();
            if (!e.getKey().equals(id) && !o.off && o.anchor == at.anchor && at.gap(o) < 0) {
                return false;
            }
        }
        return Math.min(Math.min(at.x, at.y), 1 - at.y) >= at.size / 2;
    }
}
