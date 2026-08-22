package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Punishment;
import gg.theapex.core.network.NetworkCorePunishmentBridge;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * One-shot import of local punishments.json into NetworkCore.
 */
public final class MigratePunishmentsCommand implements CommandExecutor {

    private final ApexCore plugin;

    public MigratePunishmentsCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("apex.admin.migratepunishments")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }

        NetworkCorePunishmentBridge bridge = plugin.getPunishmentManager().networkCore();
        if (!bridge.isUsingNetworkCore()) {
            sender.sendMessage(ChatUtil.color("&cNetworkCore is not available on this server."));
            return true;
        }

        int imported = 0;
        int skipped = 0;
        int failed = 0;

        Map<String, List<Punishment>> all = plugin.getPunishmentManager().exportHistorySnapshot();
        for (Map.Entry<String, List<Punishment>> entry : all.entrySet()) {
            UUID targetId;
            try {
                targetId = UUID.fromString(entry.getKey());
            } catch (IllegalArgumentException exception) {
                failed++;
                continue;
            }
            for (Punishment punishment : entry.getValue()) {
                if (punishment == null || !punishment.isActive()) {
                    skipped++;
                    continue;
                }
                // BAN = Teams jail only; migrating it as a network BAN blocks Hub.
                if (punishment.getType() == Punishment.Type.BAN) {
                    skipped++;
                    continue;
                }
                if (punishment.getExpiry() != -1L && punishment.getExpiry() <= System.currentTimeMillis()) {
                    skipped++;
                    continue;
                }
                long duration = punishment.getExpiry() == -1L
                    ? -1L
                    : Math.max(0L, punishment.getExpiry() - System.currentTimeMillis());
                boolean ok = bridge.create(
                    punishment.getType(),
                    targetId,
                    punishment.getTargetName(),
                    null,
                    punishment.getIssuer() == null ? "Migration" : punishment.getIssuer(),
                    punishment.getReason() == null ? "Migrated" : punishment.getReason(),
                    duration,
                    punishment.isCountsTowardLadder()
                );
                if (ok) {
                    imported++;
                } else {
                    failed++;
                }
            }
        }

        sender.sendMessage(ChatUtil.color(
            "&aMigration complete &7imported=&f" + imported
                + " &7skipped=&f" + skipped
                + " &7failed=&f" + failed
        ));
        return true;
    }
}
