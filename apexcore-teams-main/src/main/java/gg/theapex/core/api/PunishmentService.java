package gg.theapex.core.api;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Punishment;
import gg.theapex.core.managers.PunishmentManager;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.UUID;

public class PunishmentService {

    private final PunishmentManager manager;

    public PunishmentService(ApexCore plugin) {
        this.manager = plugin.getPunishmentManager();
    }

    public void punishLadder(String targetName, UUID targetUuid, Punishment.Type type,
                             String category, CommandSender issuer) {
        manager.issueLadderPunishment(targetName, targetUuid, issuer, type, category);
    }

    public void punishLadder(String targetName, UUID targetUuid, Punishment.Type type,
                             String category, String issuerName) {
        manager.issueLadderPunishment(targetName, targetUuid, issuerName, type, category);
    }

    public void punish(String targetName, UUID targetUuid, Punishment.Type type,
                       String reason, long durationMs, CommandSender issuer) {
        manager.issuePunishment(targetName, targetUuid, issuer, type, reason, durationMs);
    }

    public void revoke(CommandSender issuer, String targetName, UUID targetUuid,
                       Punishment.Type type, boolean falsePositive) {
        manager.revokePunishment(issuer, targetName, targetUuid, type, !falsePositive);
    }

    public boolean isMuted(Player player) {
        return manager.isMuted(player);
    }

    public boolean isBlacklisted(UUID uuid) {
        return manager.isBlacklisted(uuid);
    }

    public Punishment getActiveBan(UUID uuid) {
        return manager.getActivePunishment(uuid, Punishment.Type.BAN);
    }

    public Punishment getActiveMute(UUID uuid) {
        return manager.getActivePunishment(uuid, Punishment.Type.MUTE);
    }
}
