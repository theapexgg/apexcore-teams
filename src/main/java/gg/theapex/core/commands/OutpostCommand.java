package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.Outpost;
import gg.theapex.core.data.Outpost.*;
import gg.theapex.core.managers.OutpostManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.stream.Collectors;

public class OutpostCommand implements CommandExecutor, TabCompleter {

    private final ApexCore plugin;

    public OutpostCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Only players can use this command!");
            return true;
        }
        Player p = (Player) sender;

        // No args -> Open GUI
        if (args.length == 0) {
            plugin.getOutpostGUI().open(p);
            return true;
        }

        String sub = args[0].toLowerCase();

        switch (sub) {
            case "help":
                sendHelp(p);
                break;

            case "list":
                listOutposts(p);
                break;

            case "info":
                if (args.length < 2) {
                    p.sendMessage(ChatColor.RED + "Usage: /outpost info <outpost>");
                    return true;
                }
                showOutpostInfo(p, args[1]);
                break;

            // ===== ADMIN COMMANDS =====
            case "admin":
                if (!p.hasPermission("apex.outpost.admin")) {
                    p.sendMessage(ChatColor.RED + "No permission.");
                    return true;
                }
                if (args.length < 2) {
                    sendAdminHelp(p);
                    return true;
                }
                handleAdminCommand(p, Arrays.copyOfRange(args, 1, args.length));
                break;

            default:
                p.sendMessage(ChatColor.RED + "Unknown command. Try /outpost help");
                break;
        }

        return true;
    }

    // =========================================================================
    // PLAYER COMMANDS
    // =========================================================================

    private void sendHelp(Player p) {
        p.sendMessage(c("&8&m-----------------------------"));
        p.sendMessage(ChatUtil.channel("OUTPOST") + ChatUtil.color("&eHelp"));
        p.sendMessage(c(""));
        p.sendMessage(c(" &7/outpost &8- &fOpen GUI"));
        p.sendMessage(c(" &7/outpost list &8- &fView all outposts"));
        p.sendMessage(c(" &7/outpost info <name> &8- &fOutpost details"));
        if (p.hasPermission("apex.outpost.admin")) {
            p.sendMessage(c(" &7/outpost admin &8- &cAdmin commands"));
        }
        p.sendMessage(c("&8&m-----------------------------"));
    }

    private void listOutposts(Player p) {
        Collection<Outpost> outposts = plugin.getOutpostManager().getAllOutposts();
        if (outposts.isEmpty()) {
            p.sendMessage(c("&cNo outposts configured!"));
            return;
        }

        p.sendMessage(c("&8&m-----------------------------"));
        p.sendMessage(ChatUtil.channel("OUTPOST") + ChatUtil.color("&eAll sites"));
        p.sendMessage(c(""));

        for (Outpost op : outposts) {
            if (op.isHidden()) continue;

            String owner = "None";
            String color = "&7";
            if (plugin.getOutpostManager().isPopulationClosed(op)) {
                owner = "Closed";
                color = "&c";
            } else if (op.getController() != null) {
                Clan ownerClan = plugin.getOutpostManager().getOutpostOwner(op.getId());
                if (ownerClan != null) {
                    owner = ownerClan.getName();
                    color = "&a";
                }
            }

            p.sendMessage(c(" &e" + op.getDisplayName() + " &8- " + color + owner));
        }

        p.sendMessage(c("&8&m-----------------------------"));
    }

    private void showOutpostInfo(Player p, String outpostId) {
        Outpost op = plugin.getOutpostManager().getOutpost(outpostId);
        if (op == null) {
            p.sendMessage(c("&cOutpost not found: " + outpostId));
            return;
        }

        p.sendMessage(c("&8&m-----------------------------"));
        p.sendMessage(ChatUtil.channel("OUTPOST") + ChatUtil.color("&e" + op.getDisplayName()));
        p.sendMessage(c(""));

        // Controller
        if (op.getController() != null) {
            Clan ownerClan = plugin.getOutpostManager().getOutpostOwner(op.getId());
            p.sendMessage(c(" &7Controller: &a" + (ownerClan != null ? ownerClan.getName() : "Unknown")));
        } else {
            p.sendMessage(c(" &7Controller: &cNone"));
        }

        // Status
        int pct = op.getPercentage();
        if (op.getController() != null) {
            p.sendMessage(c(" &7Status: &aSecured " + pct + "%"));
        } else if (pct > 0) {
            p.sendMessage(c(" &7Status: &eContested " + pct + "%"));
        } else {
            p.sendMessage(c(" &7Status: &7Neutral"));
        }

        long globalLockMs = plugin.getConfig().getLong("outposts.lock-duration-ms", 900000L);
        long effLockMs = op.resolvePostCaptureLockMs(globalLockMs);
        p.sendMessage(c(" &7Capture: &f" + op.getMaxCapTime() + "s &7full bar &8| &7Lock after cap: &f"
                + Math.max(0L, effLockMs / 60000L) + "m"));

        // Buffs
        if (!op.getBuffs().isEmpty()) {
            p.sendMessage(c(""));
            p.sendMessage(c(" &6&lBUFFS:"));
            for (BuffConfig buff : op.getBuffs().values()) {
                p.sendMessage(c("  &7• " + formatBuff(buff)));
            }
        }

        // Rewards
        if (!op.getRewards().isEmpty()) {
            p.sendMessage(c(""));
            p.sendMessage(c(" &6&lREWARDS:"));
            for (Map.Entry<OutpostRewardType, RewardConfig> entry : op.getRewards().entrySet()) {
                RewardConfig reward = entry.getValue();
                String nextTime = plugin.getOutpostManager().getNextRewardTime(op.getId(), entry.getKey());
                p.sendMessage(c("  &7• " + formatReward(reward) + " &8(&7Next: " + nextTime + "&8)"));
            }
        }

        p.sendMessage(c("&8&m-----------------------------"));
    }

    // =========================================================================
    // ADMIN COMMANDS
    // =========================================================================

    private void sendAdminHelp(Player p) {
        p.sendMessage(c("&8&m-----------------------------"));
        p.sendMessage(ChatUtil.channel("OUTPOST") + ChatUtil.color("&cAdmin commands"));
        p.sendMessage(c(""));
        p.sendMessage(c(" &c/outpost admin edit"));
        p.sendMessage(c("   &7→ Open buff editor GUI"));
        p.sendMessage(c(""));
        p.sendMessage(c(" &c/outpost admin arsenal [outpost]"));
        p.sendMessage(c("   &7→ Open Arsenal loot table editor"));
        p.sendMessage(c(""));
        p.sendMessage(c(" &c/outpost admin setregion <id> <region>"));
        p.sendMessage(c("   &7→ Link outpost to WorldGuard region"));
        p.sendMessage(c(""));
        p.sendMessage(c(" &c/outpost admin neutralize <id>"));
        p.sendMessage(c("   &7→ Force neutralize an outpost"));
        p.sendMessage(c(""));
        p.sendMessage(c(" &c/outpost admin addbuff <id> <type> <properties>"));
        p.sendMessage(c("   &7→ Add a buff to an outpost"));
        p.sendMessage(c(""));
        p.sendMessage(c(" &c/outpost admin removebuff <id> <type>"));
        p.sendMessage(c("   &7→ Remove a buff from an outpost"));
        p.sendMessage(c(""));
        p.sendMessage(c(" &c/outpost admin addreward <id> <type> <interval> <properties>"));
        p.sendMessage(c("   &7→ Add a reward to an outpost"));
        p.sendMessage(c(""));
        p.sendMessage(c(" &c/outpost admin removereward <id> <type>"));
        p.sendMessage(c("   &7→ Remove a reward from an outpost"));
        p.sendMessage(c(""));
        p.sendMessage(c(" &c/outpost admin reload"));
        p.sendMessage(c("   &7→ Reload &fconfig.yml &7and rebuild outposts"));
        p.sendMessage(c("   &8(&cresets capture progress, post-capture locks, and reward timers&8)"));
        p.sendMessage(c("&8&m-----------------------------"));
    }

    private void handleAdminCommand(Player p, String[] args) {
        String action = args[0].toLowerCase();

        switch (action) {
            case "setregion":
                if (args.length < 3) {
                    p.sendMessage(c("&cUsage: /outpost admin setregion <id> <region>"));
                    return;
                }
                cmdSetRegion(p, args[1], args[2]);
                break;

            case "neutralize":
                if (args.length < 2) {
                    p.sendMessage(c("&cUsage: /outpost admin neutralize <id>"));
                    return;
                }
                cmdNeutralize(p, args[1]);
                break;

            case "addbuff":
                if (args.length < 3) {
                    p.sendMessage(c("&cUsage: /outpost admin addbuff <id> <type> [properties...]"));
                    p.sendMessage(c("&7Example: /outpost admin addbuff mint damage_boost percent:20"));
                    p.sendMessage(c("&7Example: /outpost admin addbuff forge speed level:2"));
                    return;
                }
                cmdAddBuff(p, args);
                break;

            case "removebuff":
                if (args.length < 3) {
                    p.sendMessage(c("&cUsage: /outpost admin removebuff <id> <type>"));
                    return;
                }
                cmdRemoveBuff(p, args[1], args[2]);
                break;

            case "addreward":
                if (args.length < 4) {
                    p.sendMessage(c("&cUsage: /outpost admin addreward <id> <type> <interval> [properties...]"));
                    p.sendMessage(c("&7Example: /outpost admin addreward mint money_periodic 60 amount:1000"));
                    p.sendMessage(c("&7Example: /outpost admin addreward forge crate_keys 120 crate:vote amount:2"));
                    return;
                }
                cmdAddReward(p, args);
                break;

            case "removereward":
                if (args.length < 3) {
                    p.sendMessage(c("&cUsage: /outpost admin removereward <id> <type>"));
                    return;
                }
                cmdRemoveReward(p, args[1], args[2]);
                break;

            case "reload":
                cmdReload(p);
                break;

            case "edit":
                plugin.getOutpostAdminGUI().openHub(p);
                break;

            case "arsenal":
                plugin.getArsenalLootEditorGUI().open(p, args.length >= 2 ? args[1] : "arsenal");
                break;

            case "buffs":
                listBuffTypes(p);
                break;

            case "rewards":
                listRewardTypes(p);
                break;

            default:
                sendAdminHelp(p);
                break;
        }
    }

    // ===== Admin Command Implementations =====

    private void cmdSetRegion(Player p, String outpostId, String regionName) {
        Outpost op = plugin.getOutpostManager().getOutpost(outpostId);
        if (op == null) {
            p.sendMessage(c("&cOutpost not found: " + outpostId));
            return;
        }

        plugin.getOutpostManager().setOutpostRegion(outpostId, regionName, p.getLocation());
        p.sendMessage(c("&aLinked &e" + op.getDisplayName() + " &ato region '&f" + regionName + "&a'!"));
    }

    private void cmdNeutralize(Player p, String outpostId) {
        Outpost op = plugin.getOutpostManager().getOutpost(outpostId);
        if (op == null) {
            p.sendMessage(c("&cOutpost not found: " + outpostId));
            return;
        }

        if (op.getController() == null) {
            p.sendMessage(c("&c" + op.getDisplayName() + " is already neutral!"));
            return;
        }

        plugin.getOutpostManager().forceNeutralize(outpostId);
        p.sendMessage(c("&aForce neutralized &e" + op.getDisplayName() + "&a!"));
    }

    private void cmdAddBuff(Player p, String[] args) {
        String outpostId = args[1];
        String buffTypeStr = args[2];

        Outpost op = plugin.getOutpostManager().getOutpost(outpostId);
        if (op == null) {
            p.sendMessage(c("&cOutpost not found: " + outpostId));
            return;
        }

        OutpostBuffType buffType;
        try {
            buffType = OutpostBuffType.valueOf(buffTypeStr.toUpperCase());
        } catch (IllegalArgumentException e) {
            p.sendMessage(c("&cInvalid buff type: " + buffTypeStr));
            p.sendMessage(c("&7Use /outpost admin buffs to see all types"));
            return;
        }

        BuffConfig config = new BuffConfig(buffType);

        // Parse properties (format: key:value)
        for (int i = 3; i < args.length; i++) {
            String[] prop = args[i].split(":", 2);
            if (prop.length == 2) {
                String key = prop[0];
                String value = prop[1];

                // Try to parse as number
                try {
                    if (value.contains(".")) {
                        config.set(key, Double.parseDouble(value));
                    } else {
                        config.set(key, Integer.parseInt(value));
                    }
                } catch (NumberFormatException ex) {
                    config.set(key, value); // Store as string
                }
            }
        }

        op.addBuff(buffType, config);
        plugin.getOutpostManager().saveOutpostBuffs(outpostId);
        p.sendMessage(c("&aAdded buff &e" + buffType + " &ato &e" + op.getDisplayName() + "&a!"));
        p.sendMessage(c("&7Saved to &fconfig.yml&7."));
    }

    private void cmdRemoveBuff(Player p, String outpostId, String buffTypeStr) {
        Outpost op = plugin.getOutpostManager().getOutpost(outpostId);
        if (op == null) {
            p.sendMessage(c("&cOutpost not found: " + outpostId));
            return;
        }

        OutpostBuffType buffType;
        try {
            buffType = OutpostBuffType.valueOf(buffTypeStr.toUpperCase());
        } catch (IllegalArgumentException e) {
            p.sendMessage(c("&cInvalid buff type: " + buffTypeStr));
            return;
        }

        if (!op.hasBuff(buffType)) {
            p.sendMessage(c("&c" + op.getDisplayName() + " doesn't have that buff!"));
            return;
        }

        plugin.getOutpostManager().removeOutpostBuff(outpostId, buffType, true);
        p.sendMessage(c("&aRemoved buff &e" + buffType + " &afrom &e" + op.getDisplayName() + "&a!"));
        p.sendMessage(c("&7Saved to &fconfig.yml&7."));
    }

    private void cmdAddReward(Player p, String[] args) {
        String outpostId = args[1];
        String rewardTypeStr = args[2];
        long interval;

        try {
            interval = Long.parseLong(args[3]);
        } catch (NumberFormatException e) {
            p.sendMessage(c("&cInvalid interval: " + args[3]));
            return;
        }

        Outpost op = plugin.getOutpostManager().getOutpost(outpostId);
        if (op == null) {
            p.sendMessage(c("&cOutpost not found: " + outpostId));
            return;
        }

        OutpostRewardType rewardType;
        try {
            rewardType = OutpostRewardType.valueOf(rewardTypeStr.toUpperCase());
        } catch (IllegalArgumentException e) {
            p.sendMessage(c("&cInvalid reward type: " + rewardTypeStr));
            p.sendMessage(c("&7Use /outpost admin rewards to see all types"));
            return;
        }

        RewardConfig config = new RewardConfig(rewardType, interval);

        // Parse properties
        for (int i = 4; i < args.length; i++) {
            String[] prop = args[i].split(":", 2);
            if (prop.length == 2) {
                String key = prop[0];
                String value = prop[1];

                try {
                    if (value.contains(".")) {
                        config.set(key, Double.parseDouble(value));
                    } else {
                        config.set(key, Integer.parseInt(value));
                    }
                } catch (NumberFormatException ex) {
                    config.set(key, value);
                }
            }
        }

        op.addReward(rewardType, config);
        p.sendMessage(c("&aAdded reward &e" + rewardType + " &ato &e" + op.getDisplayName() + "&a!"));
        p.sendMessage(c("&7Restart or use /outpost admin reload to apply."));
    }

    private void cmdRemoveReward(Player p, String outpostId, String rewardTypeStr) {
        Outpost op = plugin.getOutpostManager().getOutpost(outpostId);
        if (op == null) {
            p.sendMessage(c("&cOutpost not found: " + outpostId));
            return;
        }

        OutpostRewardType rewardType;
        try {
            rewardType = OutpostRewardType.valueOf(rewardTypeStr.toUpperCase());
        } catch (IllegalArgumentException e) {
            p.sendMessage(c("&cInvalid reward type: " + rewardTypeStr));
            return;
        }

        if (!op.hasReward(rewardType)) {
            p.sendMessage(c("&c" + op.getDisplayName() + " doesn't have that reward!"));
            return;
        }

        op.removeReward(rewardType);
        p.sendMessage(c("&aRemoved reward &e" + rewardType + " &afrom &e" + op.getDisplayName() + "&a!"));
        p.sendMessage(c("&7Restart or use /outpost admin reload to apply."));
    }

    private void cmdReload(Player p) {
        p.sendMessage(c("&7Reloading outpost configuration..."));
        plugin.reloadConfig();
        plugin.getOutpostManager().reloadFromConfig();
        p.sendMessage(c("&aOutposts reloaded from &fconfig.yml&a. Capture state and locks were reset."));
    }

    private void listBuffTypes(Player p) {
        p.sendMessage(c("&8&m-----------------------------"));
        p.sendMessage(ChatUtil.channel("OUTPOST") + ChatUtil.color("&eBuff types"));
        p.sendMessage(c(""));
        p.sendMessage(c(" &eDamage Buffs:"));
        p.sendMessage(c("  &7• DAMAGE_BOOST &8- &fpercent:20"));
        p.sendMessage(c("  &7• DAMAGE_REDUCTION &8- &fpercent:15"));
        p.sendMessage(c(""));
        p.sendMessage(c(" &ePotion Effects:"));
        p.sendMessage(c("  &7• SPEED &8- &flevel:2"));
        p.sendMessage(c("  &7• STRENGTH &8- &flevel:1"));
        p.sendMessage(c("  &7• RESISTANCE &8- &flevel:2"));
        p.sendMessage(c("  &7• REGENERATION &8- &flevel:1"));
        p.sendMessage(c("  &7• FIRE_RESISTANCE"));
        p.sendMessage(c("  &7• ABSORPTION &8- &flevel:2"));
        p.sendMessage(c(""));
        p.sendMessage(c(" &eEconomy Buffs:"));
        p.sendMessage(c("  &7• COIN_BOOST &8- &fpercent:10"));
        p.sendMessage(c("  &7• XP_BOOST &8- &fpercent:50 &7(vanilla XP)"));
        p.sendMessage(c("  &7• POINTS_BOOST &8- &fpercent:15"));
        p.sendMessage(c("  &7• NO_HUNGER &8- &7no props &8(&fno hunger loss&8)"));
        p.sendMessage(c("&8&m-----------------------------"));
    }

    private void listRewardTypes(Player p) {
        p.sendMessage(c("&8&m-----------------------------"));
        p.sendMessage(ChatUtil.channel("OUTPOST") + ChatUtil.color("&eReward types"));
        p.sendMessage(c(""));
        p.sendMessage(c(" &7• MONEY_PERIODIC &8- &famount:1000"));
        p.sendMessage(c(" &7• CRATE_KEYS &8- &fcrate:vote amount:2 &7or &fuse-weighted-keys"));
        p.sendMessage(c(" &7• LOOT_DROP &8- &fitems:[DIAMOND:16,GOLDEN_APPLE:4]"));
        p.sendMessage(c(" &7• CLAN_POINTS_DRIP &8- &famount:1.0"));
        p.sendMessage(c(""));
        p.sendMessage(c(" &fInterval is in seconds"));
        p.sendMessage(c("&8&m-----------------------------"));
    }

    // =========================================================================
    // HELPERS
    // =========================================================================

    private String formatBuff(BuffConfig buff) {
        switch (buff.getType()) {
            case DAMAGE_BOOST:
                return ChatColor.RED + "+" + buff.getDouble("percent", 0) + "% Damage";
            case DAMAGE_REDUCTION:
                return ChatColor.BLUE + "-" + buff.getDouble("percent", 0) + "% Damage Taken";
            case SPEED:
                return ChatColor.AQUA + "Speed " + toRoman(buff.getInt("level", 1));
            case STRENGTH:
                return ChatColor.RED + "Strength " + toRoman(buff.getInt("level", 1));
            case RESISTANCE:
                return ChatColor.BLUE + "Resistance " + toRoman(buff.getInt("level", 1));
            case REGENERATION:
                return ChatColor.LIGHT_PURPLE + "Regeneration " + toRoman(buff.getInt("level", 1));
            case COIN_BOOST:
                return ChatColor.GOLD + "+" + buff.getDouble("percent", 0) + "% Coin Drops";
            case POINTS_BOOST:
                return ChatColor.YELLOW + "+" + buff.getDouble("percent", 0) + "% Team Points";
            case XP_BOOST:
                return ChatColor.AQUA + "+" + buff.getDouble("percent", 0) + "% Vanilla XP";
            case NO_HUNGER:
                return ChatColor.GREEN + "No Hunger Loss";
            default:
                return ChatColor.GRAY + buff.getType().name();
        }
    }

    private String formatReward(RewardConfig reward) {
        switch (reward.getType()) {
            case MONEY_PERIODIC:
                return ChatColor.GREEN + "$" + reward.getInt("amount", 1000) + "/" + reward.getIntervalSeconds() + "s";
            case CRATE_KEYS:
                return ChatColor.YELLOW + "" + reward.getInt("amount", 1) + "x " + reward.getString("crate", "vote").toUpperCase() + " Keys/" + reward.getIntervalSeconds() + "s";
            case LOOT_DROP:
                return ChatColor.GOLD + "Supply Drop/" + reward.getIntervalSeconds() + "s";
            case CLAN_POINTS_DRIP:
                return ChatColor.AQUA + "+" + reward.getDouble("amount", 1.0) + " Points/" + reward.getIntervalSeconds() + "s";
            default:
                return ChatColor.GRAY + reward.getType().name();
        }
    }

    private String toRoman(int num) {
        switch (num) {
            case 1: return "I";
            case 2: return "II";
            case 3: return "III";
            case 4: return "IV";
            case 5: return "V";
            default: return String.valueOf(num);
        }
    }

    private String c(String text) {
        return ChatColor.translateAlternateColorCodes('&', text);
    }

    // =========================================================================
    // TAB COMPLETION
    // =========================================================================

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!(sender instanceof Player)) return null;
        Player p = (Player) sender;

        if (args.length == 1) {
            List<String> completions = new ArrayList<>(Arrays.asList("help", "list", "info"));
            if (p.hasPermission("apex.outpost.admin")) {
                completions.add("admin");
            }
            return completions.stream()
                    .filter(s -> s.toLowerCase().startsWith(args[0].toLowerCase()))
                    .collect(Collectors.toList());
        }

        if (args.length == 2 && args[0].equalsIgnoreCase("info")) {
            return plugin.getOutpostManager().getAllOutposts().stream()
                    .map(Outpost::getId)
                    .filter(s -> s.toLowerCase().startsWith(args[1].toLowerCase()))
                    .collect(Collectors.toList());
        }

        if (args[0].equalsIgnoreCase("admin") && p.hasPermission("apex.outpost.admin")) {
            if (args.length == 2) {
                return Arrays.asList("edit", "setregion", "neutralize", "addbuff", "removebuff",
                        "addreward", "removereward", "reload", "buffs", "rewards", "arsenal").stream()
                        .filter(s -> s.toLowerCase().startsWith(args[1].toLowerCase()))
                        .collect(Collectors.toList());
            }

            if (args.length == 3 && !args[1].equalsIgnoreCase("reload") &&
                    !args[1].equalsIgnoreCase("edit") &&
                    !args[1].equalsIgnoreCase("buffs") && !args[1].equalsIgnoreCase("rewards")) {
                return plugin.getOutpostManager().getAllOutposts().stream()
                        .map(Outpost::getId)
                        .filter(s -> s.toLowerCase().startsWith(args[2].toLowerCase()))
                        .collect(Collectors.toList());
            }

            if (args.length == 4) {
                if (args[1].equalsIgnoreCase("addbuff") || args[1].equalsIgnoreCase("removebuff")) {
                    return Arrays.stream(OutpostBuffType.values())
                            .map(Enum::name)
                            .map(String::toLowerCase)
                            .filter(s -> s.startsWith(args[3].toLowerCase()))
                            .collect(Collectors.toList());
                }
                if (args[1].equalsIgnoreCase("addreward") || args[1].equalsIgnoreCase("removereward")) {
                    return Arrays.stream(OutpostRewardType.values())
                            .map(Enum::name)
                            .map(String::toLowerCase)
                            .filter(s -> s.startsWith(args[3].toLowerCase()))
                            .collect(Collectors.toList());
                }
            }
        }

        return null;
    }
}
