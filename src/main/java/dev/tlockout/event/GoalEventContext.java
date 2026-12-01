package dev.tlockout.event;

import dev.tlockout.ChallengeManager;
import dev.tlockout.Side;
import dev.tlockout.TLockout;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Runtime context passed to a {@link GoalEvent} when checking eligibility or executing.
 *
 * @param plugin     owning plugin instance
 * @param roller     player who triggered (or was forced to spin) the wheel
 * @param rollerSide claiming player's side, or null if forced while idle / unassigned
 * @param scoreDiff  claiming side's score minus the highest opposing side's score (0 when idle)
 * @param forced     true when triggered via the admin {@code /lockout wheel} command
 */
public record GoalEventContext(
        TLockout plugin,
        Player roller,
        Side rollerSide,
        int scoreDiff,
        boolean forced) {

    /**
     * Returns the online players who should be affected by a global match event: all online
     * participating side members during an active round, or all online players when testing
     * outside an active round (e.g. via {@code /lo wheel} while idle).
     */
    public List<Player> targetParticipants() {
        ChallengeManager challenge = plugin.challenge();
        if (challenge != null && challenge.running()) {
            List<Player> participants = new ArrayList<>();
            for (Side side : challenge.sides().ordered()) {
                for (UUID memberId : side.members()) {
                    Player online = Bukkit.getPlayer(memberId);
                    if (online != null && online.isOnline()) {
                        participants.add(online);
                    }
                }
            }
            if (!participants.isEmpty()) {
                return participants;
            }
        }
        return new ArrayList<>(Bukkit.getOnlinePlayers());
    }

    /**
     * Returns online opposing players eligible as targets for PvP challenges: online members of
     * other sides during a running round, or all other online players when testing while idle.
     */
    public List<Player> onlineOpponents() {
        List<Player> opponents = new ArrayList<>();
        UUID rollerId = roller != null ? roller.getUniqueId() : null;
        ChallengeManager challenge = plugin.challenge();
        if (challenge != null && challenge.running()) {
            for (Side side : challenge.sides().ordered()) {
                if (rollerSide != null && side.id().equals(rollerSide.id())) {
                    continue;
                }
                for (UUID memberId : side.members()) {
                    if (memberId.equals(rollerId)) {
                        continue;
                    }
                    Player online = Bukkit.getPlayer(memberId);
                    if (online != null && online.isOnline()) {
                        opponents.add(online);
                    }
                }
            }
            return opponents;
        }
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!online.getUniqueId().equals(rollerId)) {
                opponents.add(online);
            }
        }
        return opponents;
    }
}
