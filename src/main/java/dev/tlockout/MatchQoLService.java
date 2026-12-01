package dev.tlockout;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.GameRules;
import org.bukkit.Keyed;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.inventory.Recipe;

/**
 * Applies Lockout quality-of-life defaults:
 * <ul>
 *   <li>One-player sleep in Overworld dimensions via vanilla {@code playersSleepingPercentage = 0}
 *       (saving and restoring the previous gamerule value when disabled).</li>
 *   <li>Unlocking all keyed crafting recipes in players' recipe books on join, reload, and round
 *       start / reset.</li>
 * </ul>
 */
public final class MatchQoLService implements Listener {

    private final TLockout plugin;
    private final Map<UUID, Integer> savedSleepPercentages = new HashMap<>();
    private List<NamespacedKey> cachedRecipeKeys = List.of();
    private boolean onePlayerSleep;
    private boolean unlockAllRecipes;

    public MatchQoLService(TLockout plugin, boolean onePlayerSleep, boolean unlockAllRecipes) {
        this.plugin = plugin;
        this.onePlayerSleep = onePlayerSleep;
        this.unlockAllRecipes = unlockAllRecipes;
        refreshRecipeCache();
    }

    public boolean onePlayerSleep() {
        return onePlayerSleep;
    }

    public boolean unlockAllRecipes() {
        return unlockAllRecipes;
    }

    public void configure(boolean onePlayerSleep, boolean unlockAllRecipes) {
        this.onePlayerSleep = onePlayerSleep;
        this.unlockAllRecipes = unlockAllRecipes;
        refreshRecipeCache();
        if (onePlayerSleep) {
            applySleepRules();
        } else {
            restoreSleepRules();
        }
        if (unlockAllRecipes) {
            unlockRecipesForAll();
        }
    }

    /** Applies both QoL defaults to all loaded Overworlds and online players. */
    public void applyAll() {
        if (onePlayerSleep) {
            applySleepRules();
        }
        if (unlockAllRecipes) {
            unlockRecipesForAll();
        }
    }

    public void applySleepRules() {
        if (!onePlayerSleep) {
            return;
        }
        for (World world : Bukkit.getWorlds()) {
            applySleepRule(world);
        }
    }

    public void restoreSleepRules() {
        for (Map.Entry<UUID, Integer> entry : savedSleepPercentages.entrySet()) {
            World world = Bukkit.getWorld(entry.getKey());
            if (world != null && entry.getValue() != null) {
                world.setGameRule(GameRules.PLAYERS_SLEEPING_PERCENTAGE, entry.getValue());
            }
        }
        savedSleepPercentages.clear();
    }

    public void unlockRecipesForAll() {
        if (!unlockAllRecipes) {
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            unlockRecipes(player);
        }
    }

    /** Unlocks all undiscovered server recipes for {@code player} when enabled. */
    public void unlockRecipes(Player player) {
        if (!unlockAllRecipes || player == null || !player.isOnline()) {
            return;
        }
        if (cachedRecipeKeys.isEmpty()) {
            refreshRecipeCache();
        }
        if (cachedRecipeKeys.isEmpty()) {
            return;
        }
        Set<NamespacedKey> known = player.getDiscoveredRecipes();
        List<NamespacedKey> missing = new ArrayList<>();
        for (NamespacedKey key : cachedRecipeKeys) {
            if (!known.contains(key)) {
                missing.add(key);
            }
        }
        if (!missing.isEmpty()) {
            player.discoverRecipes(missing);
        }
    }

    private void applySleepRule(World world) {
        if (world == null || world.getEnvironment() != World.Environment.NORMAL) {
            return;
        }
        Integer current = world.getGameRuleValue(GameRules.PLAYERS_SLEEPING_PERCENTAGE);
        savedSleepPercentages.putIfAbsent(world.getUID(), current != null ? current : 100);
        if (current == null || current != 0) {
            world.setGameRule(GameRules.PLAYERS_SLEEPING_PERCENTAGE, 0);
        }
    }

    private void refreshRecipeCache() {
        List<NamespacedKey> keys = new ArrayList<>();
        Iterator<Recipe> it = Bukkit.recipeIterator();
        while (it.hasNext()) {
            Recipe recipe = it.next();
            if (recipe instanceof Keyed keyed) {
                keys.add(keyed.getKey());
            }
        }
        cachedRecipeKeys = List.copyOf(keys);
    }

    /** Runs after {@link PlayerResetService#onJoin} (LOW) so reset joiners keep all recipes. */
    @EventHandler(priority = EventPriority.NORMAL)
    public void onJoin(PlayerJoinEvent event) {
        if (unlockAllRecipes) {
            unlockRecipes(event.getPlayer());
        }
    }

    @EventHandler
    public void onWorldLoad(WorldLoadEvent event) {
        if (onePlayerSleep) {
            applySleepRule(event.getWorld());
        }
    }
}
