package dev.tlockout.event;

import dev.tlockout.TLockout;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;

/** High-Tier Care Package reward granted for completing (or stealing) an opt-in Challenge. */
public final class ChallengeReward {

    private static final int KIT_COUNT = 3;
    private static final Sound REWARD_SOUND = Sound.sound(
            Key.key("minecraft", "ui.toast.challenge_complete"), Sound.Source.MASTER, 1.0f, 1.1f);
    private static int lastKit = -1;

    private ChallengeReward() {
    }

    public static void grantHighTierCarePackage(TLockout plugin, Player recipient) {
        if (recipient == null || !recipient.isOnline()) {
            return;
        }
        int pick = nextKitIndex();
        String kitName;
        String summary;
        List<ItemStack> items;

        switch (pick) {
            case 0 -> {
                kitName = "Apex Explorer Kit";
                summary = "Diamond Pickaxe (Eff III, Unb II), 4x Ender Pearl, 2x Golden Apple";
                items = List.of(
                        enchantedPickaxe(3, 2),
                        new ItemStack(Material.ENDER_PEARL, 4),
                        new ItemStack(Material.GOLDEN_APPLE, 2)
                );
            }
            case 1 -> {
                kitName = "Warlord Kit";
                summary = "Diamond Sword (Sharp II), 2x Golden Apple, 4x Wind Charge, 16x Cooked Beef";
                items = List.of(
                        enchantedSword(2),
                        new ItemStack(Material.GOLDEN_APPLE, 2),
                        new ItemStack(Material.WIND_CHARGE, 4),
                        new ItemStack(Material.COOKED_BEEF, 16)
                );
            }
            default -> {
                kitName = "Alchemist Kit";
                summary = "Diamond Pickaxe (Eff II), 3x Golden Apple, 4x Ender Pearl, Speed II & Fire Res Potions";
                items = List.of(
                        enchantedPickaxe(2, 0),
                        new ItemStack(Material.GOLDEN_APPLE, 3),
                        new ItemStack(Material.ENDER_PEARL, 4),
                        potion(PotionType.STRONG_SWIFTNESS),
                        potion(PotionType.LONG_FIRE_RESISTANCE)
                );
            }
        }

        for (ItemStack item : items) {
            Map<Integer, ItemStack> overflow = recipient.getInventory().addItem(item);
            for (ItemStack leftover : overflow.values()) {
                recipient.getWorld().dropItemNaturally(recipient.getLocation(), leftover);
            }
        }
        recipient.playSound(REWARD_SOUND, Sound.Emitter.self());
        recipient.sendMessage(plugin.msg("<gold><bold>High-Tier Care Package</bold> (<white>"
                + kitName + "</white>):</gold> <gray>" + summary + "</gray>"));
    }

    private static ItemStack enchantedPickaxe(int efficiencyLevel, int unbreakingLevel) {
        ItemStack pick = new ItemStack(Material.DIAMOND_PICKAXE, 1);
        if (efficiencyLevel > 0) {
            pick.addUnsafeEnchantment(Enchantment.EFFICIENCY, efficiencyLevel);
        }
        if (unbreakingLevel > 0) {
            pick.addUnsafeEnchantment(Enchantment.UNBREAKING, unbreakingLevel);
        }
        return pick;
    }

    private static ItemStack enchantedSword(int sharpnessLevel) {
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD, 1);
        if (sharpnessLevel > 0) {
            sword.addUnsafeEnchantment(Enchantment.SHARPNESS, sharpnessLevel);
        }
        return sword;
    }

    private static ItemStack potion(PotionType type) {
        ItemStack item = new ItemStack(Material.POTION, 1);
        if (item.getItemMeta() instanceof PotionMeta meta) {
            meta.setBasePotionType(type);
            item.setItemMeta(meta);
        }
        return item;
    }

    private static synchronized int nextKitIndex() {
        int pick = lastKit < 0
                ? ThreadLocalRandom.current().nextInt(KIT_COUNT)
                : (lastKit + 1 + ThreadLocalRandom.current().nextInt(KIT_COUNT - 1)) % KIT_COUNT;
        lastKit = pick;
        return pick;
    }
}
