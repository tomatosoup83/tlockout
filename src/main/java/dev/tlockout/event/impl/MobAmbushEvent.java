package dev.tlockout.event.impl;

import dev.tlockout.event.GoalEvent;
import dev.tlockout.event.GoalEventCategory;
import dev.tlockout.event.GoalEventContext;
import dev.tlockout.event.SafeTeleportHelper;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.MagmaCube;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;

/**
 * Leader hazard: spawns a small hostile ambush pack near the rolling player. Spawned Zombies and
 * Skeletons wear non-dropping leather caps so they survive daylight without gifting free armor.
 */
public final class MobAmbushEvent implements GoalEvent {

    private static final Sound AMBUSH_SOUND = Sound.sound(
            Key.key("minecraft", "entity.evoker.prepare_summon"), Sound.Source.HOSTILE, 0.9f, 0.9f);

    @Override
    public String id() {
        return "mob_ambush";
    }

    @Override
    public String displayName() {
        return "Mob Ambush";
    }

    @Override
    public String description() {
        return "Spawns a hostile mob ambush around the leader!";
    }

    @Override
    public GoalEventCategory category() {
        return GoalEventCategory.HAZARD;
    }

    @Override
    public void execute(GoalEventContext ctx) {
        Player roller = ctx.roller();
        if (roller == null || !roller.isOnline()) {
            return;
        }
        Location center = roller.getLocation();
        World world = center.getWorld();
        if (world == null) {
            return;
        }

        List<EntityType> wave = world.getEnvironment() == World.Environment.NETHER
                ? List.of(EntityType.SKELETON, EntityType.SKELETON, EntityType.BLAZE, EntityType.MAGMA_CUBE)
                : List.of(EntityType.ZOMBIE, EntityType.ZOMBIE, EntityType.SKELETON, EntityType.SPIDER);

        int spawned = 0;
        for (EntityType type : wave) {
            Optional<Location> spot = SafeTeleportHelper.findSafeNearbySpot(
                    center, 4, 8, ThreadLocalRandom.current());
            Location spawnLoc = spot.orElse(center);
            var entity = world.spawnEntity(spawnLoc, type);
            if (entity instanceof Mob mob) {
                mob.setTarget(roller);
                if (type == EntityType.ZOMBIE || type == EntityType.SKELETON) {
                    EntityEquipment equip = mob.getEquipment();
                    if (equip != null) {
                        equip.setHelmet(new ItemStack(Material.LEATHER_HELMET));
                        equip.setHelmetDropChance(0f);
                        equip.setItemInMainHandDropChance(0f);
                    }
                }
                if (mob instanceof MagmaCube cube) {
                    cube.setSize(2);
                }
            }
            spawned++;
        }

        if (spawned > 0) {
            roller.playSound(AMBUSH_SOUND, Sound.Emitter.self());
        }
    }
}
