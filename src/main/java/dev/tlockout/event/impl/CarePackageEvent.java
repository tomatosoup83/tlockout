package dev.tlockout.event.impl;

import dev.tlockout.event.GoalEvent;
import dev.tlockout.event.GoalEventCategory;
import dev.tlockout.event.GoalEventContext;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;

/** Perk event: delivers a curated Lockout utility supply bundle to the rolling player. */
public final class CarePackageEvent implements GoalEvent {

    private static final int BUNDLE_COUNT = 3;
    private static final Sound PICKUP_SOUND = Sound.sound(
            Key.key("minecraft", "entity.item.pickup"), Sound.Source.MASTER, 1.0f, 1.1f);
    private int lastBundle = -1;

    @Override
    public String id() {
        return "care_package";
    }

    @Override
    public String displayName() {
        return "Care Package";
    }

    @Override
    public String description() {
        return "Delivers a Lockout utility supply bundle";
    }

    @Override
    public GoalEventCategory category() {
        return GoalEventCategory.PERK;
    }

    @Override
    public void execute(GoalEventContext ctx) {
        Player roller = ctx.roller();
        if (roller == null || !roller.isOnline()) {
            return;
        }
        int pick = lastBundle < 0
                ? ThreadLocalRandom.current().nextInt(BUNDLE_COUNT)
                : (lastBundle + 1 + ThreadLocalRandom.current().nextInt(BUNDLE_COUNT - 1)) % BUNDLE_COUNT;
        lastBundle = pick;
        String bundleName;
        String contentsSummary;
        List<ItemStack> items;

        switch (pick) {
            case 0 -> {
                bundleName = "Mobility Pack";
                contentsSummary = "2x Ender Pearl, 4x Golden Carrot, 16x Torch";
                items = List.of(
                        new ItemStack(Material.ENDER_PEARL, 2),
                        new ItemStack(Material.GOLDEN_CARROT, 4),
                        new ItemStack(Material.TORCH, 16)
                );
            }
            case 1 -> {
                bundleName = "Nether Prep Pack";
                contentsSummary = "1x Fire Resistance Potion, 6x Cooked Beef, 32x Cobblestone";
                items = List.of(
                        fireResistancePotion(),
                        new ItemStack(Material.COOKED_BEEF, 6),
                        new ItemStack(Material.COBBLESTONE, 32)
                );
            }
            default -> {
                bundleName = "Explorer Pack";
                contentsSummary = "4x Wind Charge, 1x Water Bucket, 8x Cooked Beef";
                items = List.of(
                        new ItemStack(Material.WIND_CHARGE, 4),
                        new ItemStack(Material.WATER_BUCKET, 1),
                        new ItemStack(Material.COOKED_BEEF, 8)
                );
            }
        }

        for (ItemStack item : items) {
            Map<Integer, ItemStack> overflow = roller.getInventory().addItem(item);
            for (ItemStack leftover : overflow.values()) {
                roller.getWorld().dropItemNaturally(roller.getLocation(), leftover);
            }
        }
        roller.playSound(PICKUP_SOUND, Sound.Emitter.self());
        roller.sendMessage(ctx.plugin().msg("<green>Care Package (<white>" + bundleName
                + "</white>):</green> <gray>" + contentsSummary + "</gray>"));
    }

    private static ItemStack fireResistancePotion() {
        ItemStack potion = new ItemStack(Material.POTION, 1);
        if (potion.getItemMeta() instanceof PotionMeta meta) {
            meta.setBasePotionType(PotionType.FIRE_RESISTANCE);
            potion.setItemMeta(meta);
        }
        return potion;
    }
}
