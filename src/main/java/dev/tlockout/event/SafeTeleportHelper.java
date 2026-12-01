package dev.tlockout.event;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

/** Safe location search and teleport helpers shared across chaos/hazard events. */
public final class SafeTeleportHelper {

    private static final Sound TELEPORT_SOUND = Sound.sound(
            Key.key("minecraft", "entity.enderman.teleport"), Sound.Source.MASTER, 0.9f, 1.0f);

    private static final Set<Material> UNSAFE_FLOOR = EnumSet.of(
            Material.LAVA,
            Material.MAGMA_BLOCK,
            Material.CACTUS,
            Material.FIRE,
            Material.SOUL_FIRE,
            Material.CAMPFIRE,
            Material.SOUL_CAMPFIRE,
            Material.SWEET_BERRY_BUSH,
            Material.POWDER_SNOW,
            Material.POINTED_DRIPSTONE,
            Material.WITHER_ROSE,
            Material.COBWEB
    );

    private static final Set<Material> UNSAFE_SPACE = EnumSet.of(
            Material.FIRE,
            Material.SOUL_FIRE,
            Material.POWDER_SNOW,
            Material.COBWEB,
            Material.SWEET_BERRY_BUSH
    );

    private SafeTeleportHelper() {
    }

    /**
     * Finds a safe random destination between {@code minDist} and {@code maxDist} blocks from
     * {@code origin} in the same world, respecting the world border and dimension rules (never
     * above the Nether bedrock roof and never over End void).
     */
    public static Optional<Location> findSafeRandomLocation(Location origin, int minDist, int maxDist, Random random) {
        if (origin == null || origin.getWorld() == null) {
            return Optional.empty();
        }
        World world = origin.getWorld();
        World.Environment env = world.getEnvironment();
        int effectiveMin = switch (env) {
            case NETHER -> Math.min(minDist, 60);
            case THE_END -> Math.min(minDist, 40);
            default -> minDist;
        };
        int effectiveMax = switch (env) {
            case NETHER -> Math.min(maxDist, 140);
            case THE_END -> Math.min(maxDist, 120);
            default -> maxDist;
        };
        if (effectiveMax < effectiveMin) {
            effectiveMax = effectiveMin;
        }

        WorldBorder border = world.getWorldBorder();
        Location borderCenter = border.getCenter();
        double halfBorder = Math.max(16.0, border.getSize() / 2.0 - 16.0);

        for (int attempt = 0; attempt < 32; attempt++) {
            double angle = random.nextDouble() * Math.PI * 2.0;
            double dist = effectiveMin + random.nextDouble() * (effectiveMax - effectiveMin);
            int x = (int) Math.floor(origin.getX() + Math.cos(angle) * dist);
            int z = (int) Math.floor(origin.getZ() + Math.sin(angle) * dist);

            if (Math.abs(x - borderCenter.getX()) > halfBorder
                    || Math.abs(z - borderCenter.getZ()) > halfBorder) {
                continue;
            }

            Optional<Location> candidate = switch (env) {
                case NETHER -> scanNetherColumn(world, x, z, origin.getYaw(), origin.getPitch());
                case THE_END -> scanSurfaceColumn(world, x, z, 20, origin.getYaw(), origin.getPitch());
                default -> scanSurfaceColumn(world, x, z, world.getMinHeight() + 1, origin.getYaw(), origin.getPitch());
            };
            if (candidate.isPresent()) {
                return candidate;
            }
        }
        return Optional.empty();
    }

    /** Finds a safe nearby standing spot (e.g. for mob ambush spawning) around {@code center}. */
    public static Optional<Location> findSafeNearbySpot(Location center, int minDist, int maxDist, Random random) {
        if (center == null || center.getWorld() == null) {
            return Optional.empty();
        }
        World world = center.getWorld();
        int baseY = center.getBlockY();
        int minY = world.getMinHeight() + 1;
        int maxY = world.getEnvironment() == World.Environment.NETHER
                ? Math.min(122, world.getMaxHeight() - 3)
                : world.getMaxHeight() - 3;
        int[] yOffsets = {0, 1, -1, 2, -2, 3, -3};

        for (int attempt = 0; attempt < 24; attempt++) {
            double angle = random.nextDouble() * Math.PI * 2.0;
            double dist = minDist + random.nextDouble() * Math.max(0, maxDist - minDist);
            int x = (int) Math.floor(center.getX() + Math.cos(angle) * dist);
            int z = (int) Math.floor(center.getZ() + Math.sin(angle) * dist);
            if (!world.getWorldBorder().isInside(new Location(world, x + 0.5, baseY, z + 0.5))) {
                continue;
            }
            for (int dy : yOffsets) {
                int y = baseY + dy;
                if (y < minY || y > maxY) {
                    continue;
                }
                if (isSafeStanding(world, x, y, z)) {
                    return Optional.of(new Location(world, x + 0.5, y, z + 0.5));
                }
            }
        }
        return Optional.empty();
    }

    /** Dismounts, clears fall distance, teleports the player, and plays an enderman teleport cue. */
    public static void safeTeleport(Player player, Location destination) {
        if (player == null || !player.isOnline() || destination == null || destination.getWorld() == null) {
            return;
        }
        if (player.isInsideVehicle()) {
            player.leaveVehicle();
        }
        player.setFallDistance(0f);
        player.teleport(destination);
        player.playSound(TELEPORT_SOUND, Sound.Emitter.self());
    }

    private static Optional<Location> scanSurfaceColumn(World world, int x, int z, int minGroundY,
                                                        float yaw, float pitch) {
        Block ground = world.getHighestBlockAt(x, z);
        int y = ground.getY();
        if (y < minGroundY || y + 2 >= world.getMaxHeight()) {
            return Optional.empty();
        }
        if (!isSafeFloor(ground)) {
            return Optional.empty();
        }
        if (!isSafeSpace(world.getBlockAt(x, y + 1, z)) || !isSafeSpace(world.getBlockAt(x, y + 2, z))) {
            return Optional.empty();
        }
        return Optional.of(new Location(world, x + 0.5, y + 1.0, z + 0.5, yaw, pitch));
    }

    private static Optional<Location> scanNetherColumn(World world, int x, int z, float yaw, float pitch) {
        // Scan strictly below the Nether bedrock ceiling (y=128) and above the lava ocean (y=31).
        for (int y = 120; y >= 33; y--) {
            if (isSafeStanding(world, x, y, z)) {
                return Optional.of(new Location(world, x + 0.5, y, z + 0.5, yaw, pitch));
            }
        }
        return Optional.empty();
    }

    private static boolean isSafeStanding(World world, int x, int y, int z) {
        return isSafeFloor(world.getBlockAt(x, y - 1, z))
                && isSafeSpace(world.getBlockAt(x, y, z))
                && isSafeSpace(world.getBlockAt(x, y + 1, z));
    }

    private static boolean isSafeFloor(Block block) {
        Material type = block.getType();
        return type.isSolid() && !UNSAFE_FLOOR.contains(type);
    }

    private static boolean isSafeSpace(Block block) {
        Material type = block.getType();
        return block.isPassable() && !block.isLiquid() && !UNSAFE_SPACE.contains(type);
    }
}
