package com.limelight.loa;

/**
 * Tells from a skill's picture whether it is on cooldown. The game darkens the picture and then
 * uncovers it bit by bit, so each quarter is compared with how bright it normally is: any dark
 * quarter starts a cooldown, and only a fully bright picture ends it.
 */
class CooldownWatch {
    static final int QUARTERS = 4;
    private static final float DARK = 0.65f, BRIGHT = 0.85f;
    /** Two readings in a row, so that a single flash or effect is ignored. */
    private static final int CONFIRM = 2;
    /** Longer than any cooldown (about two minutes): the picture itself must have changed. */
    private static final int GIVE_UP = 1200;

    private final float[] normal = new float[QUARTERS];
    private boolean started, cooling;
    private int streak, coolingFor;

    /** Feed one reading of average brightness per quarter, about ten times a second. */
    void update(float[] now) {
        if (!started) {
            started = true;
            System.arraycopy(now, 0, normal, 0, QUARTERS);
            return;
        }

        boolean anyDark = false, allBright = true;
        for (int i = 0; i < QUARTERS; i++) {
            anyDark |= now[i] < normal[i] * DARK;
            allBright &= now[i] > normal[i] * BRIGHT;
        }

        streak = (cooling ? allBright : anyDark) ? streak + 1 : 0;
        if (streak >= CONFIRM) {
            cooling = !cooling;
            streak = 0;
            coolingFor = 0;
        }

        if (cooling && ++coolingFor > GIVE_UP) {
            cooling = false;
            System.arraycopy(now, 0, normal, 0, QUARTERS);
        } else if (!cooling && !anyDark) {
            // Follow slow changes in what "normal" looks like. Steps are small so that a skill
            // lighting up for a moment does not count as its normal brightness.
            for (int i = 0; i < QUARTERS; i++) {
                normal[i] = now[i] > normal[i]
                        ? Math.min(now[i], normal[i] * 1.005f + 0.05f)
                        : Math.max(now[i], normal[i] * 0.998f);
            }
        }
    }

    boolean isCooling() {
        return cooling;
    }
}
