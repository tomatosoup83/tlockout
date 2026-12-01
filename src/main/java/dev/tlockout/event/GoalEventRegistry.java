package dev.tlockout.event;

import dev.tlockout.event.impl.CarePackageEvent;
import dev.tlockout.event.impl.FeatherweightEvent;
import dev.tlockout.event.impl.GlassCannonEvent;
import dev.tlockout.event.impl.GlobalWeaknessEvent;
import dev.tlockout.event.impl.HeavyPocketsEvent;
import dev.tlockout.event.impl.MobAmbushEvent;
import dev.tlockout.event.impl.MostWantedEvent;
import dev.tlockout.event.impl.PositionSwapEvent;
import dev.tlockout.event.impl.RandomScatterEvent;
import dev.tlockout.event.impl.StealthHuntEvent;
import dev.tlockout.event.impl.SugarRushEvent;
import dev.tlockout.event.impl.TargetOnBackEvent;
import dev.tlockout.event.impl.TrailblazerEvent;
import dev.tlockout.event.impl.VitalitySurgeEvent;
import dev.tlockout.event.impl.XrayGlowEvent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Registry of all available {@link GoalEvent} implementations. */
public final class GoalEventRegistry {

    private final Map<String, GoalEvent> events = new LinkedHashMap<>();

    public static GoalEventRegistry defaults() {
        GoalEventRegistry registry = new GoalEventRegistry();
        // Perks (comeback / self boosts)
        registry.register(new VitalitySurgeEvent());
        registry.register(new TrailblazerEvent());
        registry.register(new CarePackageEvent());
        registry.register(new FeatherweightEvent());
        // Global / Chaos (affects all participants)
        registry.register(new GlobalWeaknessEvent());
        registry.register(new PositionSwapEvent());
        registry.register(new RandomScatterEvent());
        registry.register(new XrayGlowEvent());
        registry.register(new SugarRushEvent());
        // Opt-in Challenges (high risk, High-Tier Care Package reward)
        registry.register(new StealthHuntEvent());
        registry.register(new GlassCannonEvent());
        registry.register(new MostWantedEvent());
        // Leader Hazards (weighted only when ahead)
        registry.register(new TargetOnBackEvent());
        registry.register(new MobAmbushEvent());
        registry.register(new HeavyPocketsEvent());
        return registry;
    }

    public void register(GoalEvent event) {
        if (event == null || event.id() == null || event.id().isBlank()) {
            throw new IllegalArgumentException("GoalEvent must have a non-blank id");
        }
        events.put(event.id().toLowerCase(Locale.ROOT), event);
    }

    public GoalEvent byId(String id) {
        return id == null ? null : events.get(id.toLowerCase(Locale.ROOT));
    }

    public Collection<GoalEvent> all() {
        return Collections.unmodifiableCollection(events.values());
    }

    public List<String> ids() {
        return new ArrayList<>(events.keySet());
    }

    public List<GoalEvent> eligible(GoalEventContext ctx) {
        List<GoalEvent> list = new ArrayList<>();
        for (GoalEvent event : events.values()) {
            if (event.canTrigger(ctx)) {
                list.add(event);
            }
        }
        return list;
    }
}
