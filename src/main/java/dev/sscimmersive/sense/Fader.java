package dev.sscimmersive.sense;

import net.minecraft.util.math.MathHelper;

/** A value that moves toward a target a little each tick, read smoothly between ticks. */
final class Fader {
    private float previous;
    private float current;

    void keep() {
        previous = current;
    }

    void step(float target, float step) {
        if (current < target) {
            current = Math.min(target, current + step);
        } else if (current > target) {
            current = Math.max(target, current - step);
        }
    }

    /** Like {@link #step}, with different speeds going up and going down. */
    void step(float target, float up, float down) {
        step(target, current < target ? up : down);
    }

    boolean isOff() {
        return current <= 0;
    }

    float value() {
        return current;
    }

    void set(float value) {
        previous = value;
        current = value;
    }

    void reset() {
        previous = 0;
        current = 0;
    }

    float get(float tickDelta) {
        return MathHelper.lerp(tickDelta, previous, current);
    }
}
