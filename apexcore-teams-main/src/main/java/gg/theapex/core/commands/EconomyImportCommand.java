package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.economy.ApexEconomy;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * One-shot admin import of Essentials userdata balances into ApexEconomy / Mongo.
 */
public class EconomyImportCommand implements CommandExecutor, TabCompleter {

    private final ApexCore plugin;

    public EconomyImportCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("apex.admin.economyimport")) {
            sender.sendMessage(ChatUtil.color("&cYou do not have permission."));
            return true;
        }

        ApexEconomy apexEconomy = plugin.getApexEconomy();
        if (apexEconomy == null) {
            sender.sendMessage(ChatUtil.color("&cNative ApexEconomy is not active. Disable external economy plugins first."));
            return true;
        }

        if (args.length < 1) {
            sender.sendMessage(ChatUtil.color("&cUsage: /economyimport <essentials-userdata-folder>"));
            sender.sendMessage(ChatUtil.color("&7Example: &f/economyimport plugins/Essentials/userdata"));
            return true;
        }

        File folder = new File(args[0]);
        if (!folder.isDirectory()) {
            sender.sendMessage(ChatUtil.color("&cFolder not found: &f" + folder.getAbsolutePath()));
            return true;
        }

        File[] files = folder.listFiles();
        if (files == null || files.length == 0) {
            sender.sendMessage(ChatUtil.color("&cNo files found in &f" + folder.getAbsolutePath()));
            return true;
        }

        sender.sendMessage(ChatUtil.color("&eImporting Essentials balances from &f" + folder.getAbsolutePath() + "&e..."));

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, new Runnable() {
            @Override
            public void run() {
                int imported = 0;
                int skipped = 0;
                int failed = 0;

                for (File file : files) {
                    if (file == null || !file.getName().endsWith(".yml")) continue;

                    String idPart = file.getName().substring(0, file.getName().length() - 4);
                    UUID uuid;
                    try {
                        uuid = UUID.fromString(idPart);
                    } catch (IllegalArgumentException e) {
                        skipped++;
                        continue;
                    }

                    try {
                        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
                        double money = yaml.getDouble("money", 0D);
                        if (!Double.isFinite(money) || money < 0D) money = 0D;
                        String name = yaml.getString("last-account-name", yaml.getString("lastAccountName", null));

                        apexEconomy.syncFromProfile(uuid, name, money);
                        plugin.getPlayerDataManager().importBalance(uuid, money, name);
                        imported++;
                    } catch (Exception e) {
                        failed++;
                        plugin.getLogger().warning("[EconomyImport] Failed " + file.getName() + ": " + e.getMessage());
                    }
                }

                final int importedFinal = imported;
                final int skippedFinal = skipped;
                final int failedFinal = failed;
                plugin.getServer().getScheduler().runTask(plugin, new Runnable() {
                    @Override
                    public void run() {
                        sender.sendMessage(ChatUtil.color("&aEconomy import complete. &7Imported: &f" + importedFinal
                                + "&7, skipped: &f" + skippedFinal + "&7, failed: &f" + failedFinal + "&7."));
                        if (plugin.getBalanceTopManager() != null) {
                            plugin.getBalanceTopManager().clearCachedTop();
                            plugin.getBalanceTopManager().updateTop();
                        }
                    }
                });
            }
        });

        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("apex.admin.economyimport")) {
            return Collections.emptyList();
        }
        if (args.length == 1) {
            List<String> suggestions = new ArrayList<String>();
            suggestions.add("plugins/Essentials/userdata");
            return suggestions;
        }
        return Collections.emptyList();
    }
}
