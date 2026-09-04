package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.DTCManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public class DTCCommand implements CommandExecutor, TabCompleter {

    private static final String ADMIN_PERMISSION = "apex.dtc.admin";

    private final ApexCore plugin;
    private final DTCManager manager;

    public DTCCommand(ApexCore plugin) {
        this.plugin = plugin;
        this.manager = plugin.getDTCManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command,
                             String label, String[] args) {
        if (manager == null) {
            message(sender, "&cDestroy The Core is unavailable.");
            return true;
        }

        if (args.length == 0 || args[0].equalsIgnoreCase("status")
                || args[0].equalsIgnoreCase("info")) {
            sendStatus(sender);
            return true;
        }

        if (!sender.hasPermission(ADMIN_PERMISSION)) {
            message(sender, "&cYou do not have permission.");
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "help":
                sendAdminHelp(sender);
                return true;
            case "setblock":
            case "setcore":
                setCore(sender, args);
                return true;
            case "setspawn":
                setSpawn(sender, args);
                return true;
            case "sethealth":
            case "setlives":
                setHealth(sender, args);
                return true;
            case "start":
                start(sender, args);
                return true;
            case "stop":
                if (!manager.isActive() && !manager.isPendingStart()) {
                    message(sender, "&cThere is no active DTC event.");
                } else {
                    manager.stop(true);
                    message(sender, "&7DTC stopped and the core was restored.");
                }
                return true;
            case "reset":
                manager.resetCore();
                message(sender, "&7The core was restored with &f"
                        + manager.getMaxHealth() + " lives&7.");
                return true;
            case "tp":
            case "teleport":
                teleport(sender, args);
                return true;
            case "reload":
                if (manager.isActive()) {
                    message(sender, "&cStop the active DTC event before reloading.");
                    return true;
                }
                plugin.reloadConfig();
                manager.reload();
                message(sender, "&aDTC settings reloaded.");
                return true;
            default:
                sendAdminHelp(sender);
                return true;
        }
    }

    @SuppressWarnings("deprecation")
    private void setCore(CommandSender sender, String[] args) {
        if (!(sender instanceof Player)) {
            message(sender, "&cOnly players can claim a core block.");
            return;
        }
        if (manager.isActive()) {
            message(sender, "&cStop the active DTC event before changing its core.");
            return;
        }

        int siteId = 1;
        Integer lives = null;
        if (args.length >= 2) {
            Integer parsedSite = tryParseSite(args[1]);
            if (parsedSite != null) {
                siteId = parsedSite;
                if (args.length >= 3) {
                    lives = parseLives(sender, args[2]);
                    if (lives == null) return;
                }
            } else {
                lives = parseLives(sender, args[1]);
                if (lives == null) return;
            }
        }

        Player player = (Player) sender;
        HashSet<Byte> transparent = new HashSet<>();
        transparent.add((byte) Material.AIR.getId());
        Block block = player.getTargetBlock(transparent, 10);
        if (block == null || block.getType() == Material.AIR) {
            message(sender, "&cLook directly at the block you want to claim.");
            return;
        }

        manager.setCore(siteId, block, lives);
        Location location = block.getLocation();
        message(sender, "&aClaimed &fsite " + siteId + " &acore at &f"
                + location.getWorld().getName()
                + " " + location.getBlockX() + ", "
                + location.getBlockY() + ", "
                + location.getBlockZ() + "&a.");
        message(sender, "&7Core lives: &f" + manager.getMaxHealth()
                + " &8· &7Sites ready: &f" + manager.readySiteCount()
                + "&7/&f" + DTCManager.SITE_COUNT);
    }

    private void setSpawn(CommandSender sender, String[] args) {
        if (!(sender instanceof Player)) {
            message(sender, "&cOnly players can set the staff teleport.");
            return;
        }
        Integer siteId = 1;
        if (args.length >= 2) {
            siteId = parseSite(sender, args[1]);
            if (siteId == null) return;
        }
        Player player = (Player) sender;
        manager.setEventSpawn(siteId.intValue(), player.getLocation());
        message(sender, "&aSite " + siteId + " staff teleport set to your location.");
    }

    private void setHealth(CommandSender sender, String[] args) {
        if (args.length < 2) {
            message(sender, "&cUsage: /dtc sethealth <lives>");
            return;
        }
        Integer lives = parseLives(sender, args[1]);
        if (lives == null) return;
        if (manager.isActive()) {
            message(sender, "&cStop DTC before changing its maximum lives.");
            return;
        }
        manager.setMaxHealth(lives);
        message(sender, "&aCore lives set to &f" + lives + "&a.");
    }

    private void start(CommandSender sender, String[] args) {
        int siteId = 0;
        if (args.length >= 2) {
            Integer parsed = parseSite(sender, args[1]);
            if (parsed == null) return;
            siteId = parsed.intValue();
        }
        String error = manager.start(siteId);
        if (error != null) {
            message(sender, "&c" + error);
        } else {
            int live = manager.getActiveSiteId();
            message(sender, "&aDestroy The Core started at &fsite " + live
                    + " &awith &f" + manager.getMaxHealth() + " lives&a.");
        }
    }

    private void teleport(CommandSender sender, String[] args) {
        if (!(sender instanceof Player)) {
            message(sender, "&cOnly players can teleport.");
            return;
        }
        int siteId = 0;
        if (args.length >= 2) {
            Integer parsed = parseSite(sender, args[1]);
            if (parsed == null) return;
            siteId = parsed.intValue();
        }
        if (!manager.teleportToEvent((Player) sender, siteId)) {
            message(sender, "&cNo loaded DTC core/spawn is configured.");
            return;
        }
        int dest = siteId > 0 ? siteId : manager.getActiveSiteId();
        message(sender, dest > 0
                ? "&7Teleported to DTC site " + dest + "."
                : "&7Teleported to the DTC lookout.");
    }

    private Integer parseLives(CommandSender sender, String raw) {
        try {
            int lives = Integer.parseInt(raw);
            if (lives < 1 || lives > 1_000_000) {
                message(sender, "&cLives must be between 1 and 1,000,000.");
                return null;
            }
            return lives;
        } catch (NumberFormatException ex) {
            message(sender, "&c'" + raw + "' is not a valid number of lives.");
            return null;
        }
    }

    private void sendStatus(CommandSender sender) {
        sender.sendMessage(ChatUtil.color("&8&m----------------------------------------"));
        sender.sendMessage(ChatUtil.color("&5&lDESTROY THE CORE"));
        sender.sendMessage(ChatUtil.color("&7Status: " + statusLabel()));
        for (int i = 1; i <= DTCManager.SITE_COUNT; i++) {
            sender.sendMessage(ChatUtil.color("&7Site " + i + ": "
                    + formatSite(i)));
        }
        if (manager.isActive() && manager.getActiveSiteId() > 0) {
            sender.sendMessage(ChatUtil.color("&7Live site: &f"
                    + manager.getActiveSiteId()));
        } else if (manager.getLastSiteId() > 0) {
            sender.sendMessage(ChatUtil.color("&7Last site: &f"
                    + manager.getLastSiteId()));
        }
        sender.sendMessage(ChatUtil.color("&7Lives: &f"
                + manager.getHealth() + "&7/&f" + manager.getMaxHealth()));
        sender.sendMessage(ChatUtil.color("&7Reward: &a$"
                + formatNumber(manager.getMoneyReward())
                + " &7+ &6" + formatNumber(manager.getClanPointsReward())
                + " Team Points"
                + tokenRewardSuffix()));
        if (!manager.isActive()) {
            long next = manager.getSecondsUntilNext();
            if (next != Long.MAX_VALUE) {
                sender.sendMessage(ChatUtil.color("&7Next: &e" + formatEta(next)));
            }
            List<String> today = manager.getScheduledTimes();
            if (!today.isEmpty()) {
                String when = manager.isWeekendScheduleToday() ? "weekend" : "weekday";
                sender.sendMessage(ChatUtil.color("&7Today &8(&7" + when + "&8): &f"
                        + String.join("&7, &f", today)));
            }
        }

        if (manager.isActive()) {
            List<Map.Entry<UUID, Integer>> top = manager.getTopDamage(3);
            if (!top.isEmpty()) {
                sender.sendMessage(ChatUtil.color("&7Top Damage:"));
                int place = 1;
                for (Map.Entry<UUID, Integer> entry : top) {
                    OfflinePlayer player =
                            Bukkit.getOfflinePlayer(entry.getKey());
                    String name = player.getName() == null
                            ? entry.getKey().toString() : player.getName();
                    sender.sendMessage(ChatUtil.color("&8  #" + place++
                            + " &f" + name + " &8- &d"
                            + entry.getValue() + " breaks"));
                }
            }
        }

        if (sender.hasPermission(ADMIN_PERMISSION)) {
            sender.sendMessage(ChatUtil.color(
                    "&8Admin: &f/dtc help"));
        }
        sender.sendMessage(ChatUtil.color("&8&m----------------------------------------"));
    }

    private String statusLabel() {
        if (manager.isActive()) return "&a&lACTIVE";
        if (manager.isPendingStart()) return "&e&lSTARTING";
        return "&c&lINACTIVE";
    }

    private static String formatEta(long seconds) {
        if (seconds <= 0L) return "now";
        long hours = seconds / 3600L;
        long minutes = (seconds % 3600L) / 60L;
        if (hours > 0L) {
            if (minutes > 0L) return hours + "h " + minutes + "m";
            return hours + "h";
        }
        if (minutes > 0L) return minutes + "m";
        return "<1m";
    }

    private String tokenRewardSuffix() {
        if (plugin.getTeamTokenManager() == null) return "";
        int tokens = plugin.getTeamTokenManager().getConfiguredTokens("dtc-win");
        if (tokens <= 0) return "";
        return " &7+ &b" + tokens + " Tokens";
    }

    private String formatSite(int siteId) {
        DTCManager.DtcSite site = manager.getSite(siteId);
        if (site == null || !site.hasCore()) {
            return ChatUtil.color("&cNot set");
        }
        Location location = site.getCoreLocation();
        String live = manager.isActive() && manager.getActiveSiteId() == siteId
                ? " &aLIVE" : "";
        return ChatUtil.color("&f" + site.getMaterial().name()
                + " &8- &f" + location.getWorld().getName() + " "
                + location.getBlockX() + ", "
                + location.getBlockY() + ", "
                + location.getBlockZ() + live);
    }

    private Integer parseSite(CommandSender sender, String raw) {
        Integer site = tryParseSite(raw);
        if (site != null) return site;
        message(sender, "&cSite must be &f1 &cor &f2&c.");
        return null;
    }

    private static Integer tryParseSite(String raw) {
        if (raw == null) return null;
        if (raw.equals("1") || raw.equalsIgnoreCase("a")) return 1;
        if (raw.equals("2") || raw.equalsIgnoreCase("b")) return 2;
        return null;
    }

    private void sendAdminHelp(CommandSender sender) {
        sender.sendMessage(ChatUtil.color("&8&m----------------------------------------"));
        sender.sendMessage(ChatUtil.color("&5&lDTC ADMIN SETUP"));
        sender.sendMessage(ChatUtil.color(
                "&d/dtc setblock <1|2> [lives] &8- &7Claim the block you look at"));
        sender.sendMessage(ChatUtil.color(
                "&d/dtc setspawn <1|2> &8- &7Staff teleport lookout"));
        sender.sendMessage(ChatUtil.color(
                "&d/dtc sethealth <lives> &8- &7Change core durability"));
        sender.sendMessage(ChatUtil.color(
                "&d/dtc start [1|2] &8- &7Start (random site if omitted)"));
        sender.sendMessage(ChatUtil.color(
                "&d/dtc stop &8- &7Stop without rewards"));
        sender.sendMessage(ChatUtil.color(
                "&d/dtc reset &8- &7Restore both cores and all lives"));
        sender.sendMessage(ChatUtil.color(
                "&d/dtc tp [1|2] &8- &7Teleport to a lookout or core"));
        sender.sendMessage(ChatUtil.color(
                "&d/dtc reload &8- &7Reload DTC settings"));
        sender.sendMessage(ChatUtil.color("&8&m----------------------------------------"));
    }

    private static String formatNumber(double number) {
        if (Math.abs(number - Math.rint(number)) < 0.001D) {
            return String.format(Locale.US, "%,.0f", number);
        }
        return String.format(Locale.US, "%,.1f", number);
    }

    private void message(CommandSender sender, String message) {
        sender.sendMessage(ChatUtil.channel("DTC") + ChatUtil.color(message));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command,
                                      String alias, String[] args) {
        if (args.length == 1) {
            List<String> options = new ArrayList<>(
                    Collections.singletonList("status"));
            if (sender.hasPermission(ADMIN_PERMISSION)) {
                options.addAll(Arrays.asList("help", "setblock", "setcore", "setspawn",
                        "sethealth", "start", "stop", "reset", "tp",
                        "reload"));
            }
            return startsWith(options, args[0]);
        }
        if (args.length == 2 && sender.hasPermission(ADMIN_PERMISSION)) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if (sub.equals("sethealth") || sub.equals("setlives")
                    || sub.equals("setblock") || sub.equals("setcore")) {
                List<String> options = new ArrayList<String>(
                        Arrays.asList("1", "2", "100", "250", "500", "1000"));
                return startsWith(options, args[1]);
            }
            if (sub.equals("setspawn") || sub.equals("start")
                    || sub.equals("tp") || sub.equals("teleport")) {
                return startsWith(Arrays.asList("1", "2"), args[1]);
            }
        }
        if (args.length == 3 && sender.hasPermission(ADMIN_PERMISSION)
                && (args[0].equalsIgnoreCase("setblock")
                || args[0].equalsIgnoreCase("setcore"))) {
            return startsWith(Arrays.asList("100", "250", "500", "1000"),
                    args[2]);
        }
        return Collections.emptyList();
    }

    private List<String> startsWith(List<String> options, String input) {
        String lower = input.toLowerCase(Locale.ROOT);
        List<String> matches = new ArrayList<>();
        for (String option : options) {
            if (option.toLowerCase(Locale.ROOT).startsWith(lower)) {
                matches.add(option);
            }
        }
        return matches;
    }
}
