package com.vanta.client.utilities;

/** Frame-rate independent exponential easing toward a target. */
public final class Anim {
    private float value;
    private long last = -1;

    public Anim(float initial) { value = initial; }

    public float value() { return value; }

    public float update(float target, float speed) {
        return update(target, speed, System.nanoTime());
    }

    public float update(float target, float speed, long nanos) {
        float dt = last < 0 ? 0 : Math.min(0.1f, (nanos - last) / 1_000_000_000f);
        last = nanos;
        value += (target - value) * (float) (1 - Math.exp(-speed * dt));
        if (Math.abs(target - value) < 0.001f) value = target;
        return value;
    }
}
