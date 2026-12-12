package com.vanta.client.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Minimal typed publish/subscribe used to decouple modules from notifications and saving. */
public final class EventManager {
    public record ModuleToggled(Module module, boolean enabled) { }
    public record SettingsChanged() { }

    private final Map<Class<?>, List<Consumer<Object>>> listeners = new HashMap<>();

    @SuppressWarnings("unchecked")
    public <E> void subscribe(Class<E> type, Consumer<? super E> listener) {
        listeners.computeIfAbsent(type, k -> new ArrayList<>()).add((Consumer<Object>) listener);
    }

    public void post(Object event) {
        List<Consumer<Object>> list = listeners.get(event.getClass());
        if (list == null) return;
        for (Consumer<Object> c : list) c.accept(event);
    }
}
