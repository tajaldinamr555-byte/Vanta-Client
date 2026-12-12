package com.vanta.client.utilities;

import java.util.ArrayList;
import java.util.List;

/** Plans slot swaps that order items by key, with empty slots last. */
public final class SortPlanner {
    private SortPlanner() { }

    public record Swap(int a, int b) { }

    /**
     * @param keys one entry per slot, null when empty. Slots with equal keys are interchangeable.
     */
    public static List<Swap> plan(List<String> keys) {
        List<String> work = new ArrayList<>(keys);
        List<String> goal = new ArrayList<>(keys);
        goal.sort((x, y) -> x == null ? (y == null ? 0 : 1) : y == null ? -1 : x.compareTo(y));
        List<Swap> swaps = new ArrayList<>();
        for (int i = 0; i < work.size(); i++) {
            if (java.util.Objects.equals(work.get(i), goal.get(i))) continue;
            for (int j = i + 1; j < work.size(); j++) {
                if (java.util.Objects.equals(work.get(j), goal.get(i))) {
                    swaps.add(new Swap(i, j));
                    java.util.Collections.swap(work, i, j);
                    break;
                }
            }
        }
        return swaps;
    }
}
