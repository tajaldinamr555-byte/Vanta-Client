package com.vanta.client.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Bounded queue of popups; drawing lives in the HUD layer. */
public final class Notifications {
    public record Note(String text, long created, long duration) {
        /** 0..1 visibility including the fade in and fade out. */
        public float visibility(long now, long fade) {
            long age = now - created;
            if (age < 0 || age >= duration) return 0;
            float in = Math.min(1f, age / (float) fade);
            float out = Math.min(1f, (duration - age) / (float) fade);
            return Math.min(in, out);
        }
    }

    private final ArrayDeque<Note> notes = new ArrayDeque<>();

    public void push(String text, long now, long duration) {
        notes.addLast(new Note(text, now, duration));
        while (notes.size() > 5) notes.removeFirst();
    }

    public List<Note> visible(long now) {
        notes.removeIf(n -> now - n.created() >= n.duration());
        return new ArrayList<>(notes);
    }
}
