package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.events.GameEvent;
import gg.theapex.core.events.KothEvent;
import gg.theapex.core.managers.KothHill;
import gg.theapex.core.managers.KothManager;
import gg.theapex.core.utils.KothRegionUtil;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.bukkit.inventory.ItemStack;
import java.util.stream.Collectors;

public class KothCommand implements CommandExecutor {

    private final ApexCore plugin;

    public KothCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {

        if (args.length == 0) {
            if (sender instanceof Player) {
                plugin.getKothGUI().open((Player) sender);
            } else {
                sendInfo(sender);
            }
            return true;
        }

        String sub = args[0].toLowerCase();

        switch (sub) {
            case "help":
            case "info":
                sendInfo(sender);
                break;

            case "gui":
                if (sender instanceof Player) plugin.getKothGUI().open((Player) sender);
                break;

            case "schedule":
                if (args.length > 1) {
                    String schedSub = args[1].toLowerCase();
                    if ((schedSub.equals("edit") || schedSub.equals("gui")) && sender instanceof Player) {
                        if (!checkPerm(sender)) return true;
                        plugin.getKothScheduleGUI().openList((Player) sender);
                        break;
                    }
                }
                sendSchedule(sender);
                break;

            case "rewards":
                if (!checkPerm(sender)) return true;
                if (!(sender instanceof Player)) {
                    sender.sendMessage(c("&cPlayers only."));
                    return true;
                }
                plugin.getKothRewardsGUI().openHub((Player) sender);
                break;


            case "start":
                if (!checkPerm(sender)) return true;
                KothEvent.KothType type = KothEvent.KothType.STANDARD;
                KothHill hill = KothHill.SNOW;
                if (args.length > 1) {
                    if (args[1].equalsIgnoreCase("conquest")) {
                        type = KothEvent.KothType.CONQUEST;
                    } else if (args[1].equalsIgnoreCase("citadel")) {
                        type = KothEvent.KothType.CITADEL;
                    } else {
                        hill = KothHill.fromConfig(args[1]);
                    }
                }
                plugin.getKothManager().startEvent(type, hill);
                String eventLabel;
                if (type == KothEvent.KothType.CITADEL) eventLabel = "CITADEL";
                else if (type == KothEvent.KothType.CONQUEST) eventLabel = "CONQUEST";
                else eventLabel = hill.name() + " KoTH";
                sender.sendMessage(c("&a✓ Force-started &e" + eventLabel + "&a!"));
                break;

            case "stop":
                if (!checkPerm(sender)) return true;
                if (!plugin.getKothManager().isRunning()) {
                    sender.sendMessage(c("&cNo KoTH is currently running."));
                    return true;
                }
                plugin.getKothManager().stopKoth();
                sender.sendMessage(c("&c✗ Stopped active KoTH."));
                break;

            // /koth setregion <snow|end|dinosaur|conquest|koth> [regionName]
            // /koth setregion <regionName>   (backwards-compat — sets snow region)
            case "setregion":
                if (!checkPerm(sender)) return true;
                if (args.length < 2) {
                    sender.sendMessage(c("&cUsage: /koth setregion <snow|end|dinosaur|conquest> [region]"));
                    sender.sendMessage(c("&7Omit region while standing in the cap to use WG at your feet."));
                    return true;
                }
                String zone = args[1].toLowerCase();
                KothManager kmSet = plugin.getKothManager();
                if (zone.equals("conquest")) {
                    if (args.length >= 3) {
                        kmSet.setConquestRegion(args[2]);
                        sender.sendMessage(c("&a✓ Conquest region set to &f" + args[2]));
                    } else if (sender instanceof Player) {
                        kmSet.setConquestRegionFromFeet((Player) sender);
                    } else {
                        sender.sendMessage(c("&cUsage: /koth setregion conquest <region>"));
                    }
                } else if (zone.equals("end")) {
                    if (args.length >= 3) {
                        kmSet.setEndRegion(args[2]);
                        sender.sendMessage(c("&a✓ End KoTH region set to &f" + args[2]));
                    } else if (sender instanceof Player) {
                        kmSet.setEndRegionFromFeet((Player) sender);
                    } else {
                        sender.sendMessage(c("&cUsage: /koth setregion end <region>"));
                    }
                } else if (zone.equals("dinosaur") || zone.equals("dino")) {
                    if (args.length >= 3) {
                        kmSet.setDinosaurRegion(args[2]);
                        sender.sendMessage(c("&a✓ Dinosaur KoTH region set to &f" + args[2]));
                    } else if (sender instanceof Player) {
                        kmSet.setDinosaurRegionFromFeet((Player) sender);
                    } else {
                        sender.sendMessage(c("&cUsage: /koth setregion dinosaur <region>"));
                    }
                } else if (zone.equals("snow") || zone.equals("koth")) {
                    if (args.length >= 3) {
                        kmSet.setKothRegion(args[2]);
                        sender.sendMessage(c("&a✓ Snow KoTH region set to &f" + args[2]));
                    } else if (sender instanceof Player) {
                        kmSet.setKothRegionFromFeet((Player) sender);
                    } else {
                        sender.sendMessage(c("&cUsage: /koth setregion snow <region>"));
                    }
                } else {
                    kmSet.setKothRegion(args[1]);
                    sender.sendMessage(c("&a✓ Snow KoTH region set to &f" + args[1]));
                }
                break;

            case "setconquestspawn":
                if (!checkPerm(sender)) return true;
                handleConquestSpawn(sender, args, false);
                break;

            case "setdinosaurspawn":
                if (!checkPerm(sender)) return true;
                handleDinosaurSpawn(sender, args);
                break;

            // /koth setspawn — deprecated alias for Conquest menu TP spawns
            case "setspawn":
                if (!checkPerm(sender)) return true;
                handleConquestSpawn(sender, args, true);
                break;

            // /koth setcap <add|clear|list|remove <#>>
            case "setcap":
                if (!checkPerm(sender)) return true;
                if (!(sender instanceof Player)) {
                    sender.sendMessage(c("&cPlayers only."));
                    return true;
                }
                Player capPlayer = (Player) sender;
                KothManager kmCap = plugin.getKothManager();
                String capSub = args.length > 1 ? args[1].toLowerCase() : "help";
                switch (capSub) {
                    case "add":
                        kmCap.addConquestCapFromFeet(capPlayer);
                        break;
                    case "clear":
                        kmCap.clearConquestCaps();
                        capPlayer.sendMessage(c("&c✗ Cleared all small Conquest caps (&7main zone unchanged&c)."));
                        break;
                    case "remove":
                        if (args.length < 3) {
                            capPlayer.sendMessage(c("&cUsage: &f/koth setcap remove <#> &7(see &f/koth setcap list&7)"));
                            break;
                        }
                        try {
                            int n = Integer.parseInt(args[2]);
                            List<String> caps = kmCap.getConquestCaps();
                            if (n < 1 || n > caps.size()) {
                                capPlayer.sendMessage(c("&cInvalid index. You have &f" + caps.size() + " &csmall caps."));
                                break;
                            }
                            String removed = caps.get(n - 1);
                            kmCap.removeConquestCap(n);
                            capPlayer.sendMessage(c("&a✓ Removed Conquest cap &f#" + n + " &8(" + removed + "&8)&a."));
                        } catch (NumberFormatException ex) {
                            capPlayer.sendMessage(c("&cInvalid number."));
                        }
                        break;
                    case "list":
                        capPlayer.sendMessage(c("&5&lConquest caps &8(" + kmCap.getConquestCapRegions().size() + " scoring zones):"));
                        capPlayer.sendMessage(c("  &8Main &7— &f" + kmCap.getConquestRegion()));
                        List<String> smallCaps = kmCap.getConquestCaps();
                        for (int i = 0; i < smallCaps.size(); i++) {
                            capPlayer.sendMessage(c("  &8#" + (i + 1) + " &7— &f" + smallCaps.get(i)));
                        }
                        if (smallCaps.isEmpty()) {
                            capPlayer.sendMessage(c("  &7No small caps — use &f/koth setcap add &7or setup GUI."));
                        }
                        break;
                    default:
                        capPlayer.sendMessage(c("&7Usage: &f/koth setcap <add|clear|list|remove <#>>"));
                }
                break;

            case "setup":
            case "editor":
                if (!checkPerm(sender)) return true;
                if (!(sender instanceof Player)) {
                    sender.sendMessage(c("&cPlayers only."));
                    return true;
                }
                plugin.getKothSetupGUI().open((Player) sender);
                break;

            case "where":
            case "regions":
                if (!checkPerm(sender)) return true;
                if (!(sender instanceof Player)) {
                    sender.sendMessage(c("&cPlayers only."));
                    return true;
                }
                Player wp = (Player) sender;
                List<String> regIds = KothRegionUtil.listRegionIdsAt(wp.getLocation());
                wp.sendMessage(c("&6WG at your feet &8(" + wp.getWorld().getName() + " "
                        + wp.getLocation().getBlockX() + "," + wp.getLocation().getBlockY() + "," + wp.getLocation().getBlockZ() + ")"));
                if (regIds.isEmpty()) {
                    wp.sendMessage(c("  &7No named regions (except possibly &f__global__&7)."));
                } else {
                    for (int i = 0; i < regIds.size(); i++) {
                        wp.sendMessage(c("  &8#" + (i + 1) + " &f" + regIds.get(i)));
                    }
                    wp.sendMessage(c("  &7Tip: &f/koth setregion end &7or &f/koth setup &7(GUI)."));
                }
                break;

            // /koth status — admin diagnostic view
            case "status":
                sendStatus(sender);
                break;

            case "next":
                sendNextKoth(sender);
                break;

            case "scan":
                if (!checkPerm(sender)) return true;
                if (sender instanceof Player) {
                    Player scanPlayer = (Player) sender;
                    ItemStack held = scanPlayer.getItemInHand();
                    if (held != null && held.getType() != Material.AIR && (args.length == 1 || args[1].equalsIgnoreCase("item"))) {
                        handleItemScan(sender);
                        break;
                    }
                }
                boolean fullScan = true;
                if (args.length > 1) {
                    String mode = args[1].toLowerCase();
                    if (mode.equals("quick")) {
                        fullScan = false;
                    } else if (!mode.equals("full") && !mode.equals("flare")) {
                        sender.sendMessage(c("&cUsage: /koth scan [item|quick|full|flare]"));
                        return true;
                    }
                }
                plugin.getKothFlareScanner().runScan(sender, fullScan);
                break;

            case "clearflares":
                if (!checkPerm(sender)) return true;
                if (args.length < 2) {
                    sender.sendMessage(c("&cUsage: /koth clearflares <player|*>"));
                    return true;
                }
                plugin.getKothFlareScanner().runClear(sender, args[1]);
                break;

            default:
                sender.sendMessage(c("&cUnknown subcommand. Try &f/koth help"));
                break;
        }

        return true;
    }

    private void handleItemScan(CommandSender sender) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(c("&cPlayers only."));
            return;
        }
        Player staff = (Player) sender;
        ItemStack needle = staff.getItemInHand();
        if (needle == null || needle.getType() == Material.AIR) {
            staff.sendMessage(c("&cHold the item you want to scan for."));
            return;
        }
        int holders = 0;
        int total = 0;
        staff.sendMessage(c("&6&lKoTH Scan &8» &7Scanning for held item..."));
        for (Player target : plugin.getServer().getOnlinePlayers()) {
            int count = countSimilar(target.getInventory().getContents(), needle)
                    + countSimilar(target.getInventory().getArmorContents(), needle)
                    + countSimilar(target.getEnderChest().getContents(), needle);
            if (count > 0) {
                holders++;
                total += count;
                staff.sendMessage(c(" &8» &f" + target.getName() + " &7has &e" + count + "&7 similar item(s)."));
            }
        }
        int dropped = 0;
        for (World world : plugin.getServer().getWorlds()) {
            for (Item entity : world.getEntitiesByClass(Item.class)) {
                ItemStack stack = entity.getItemStack();
                if (stack != null && stack.isSimilar(needle)) {
                    dropped += Math.max(1, stack.getAmount());
                }
            }
        }
        staff.sendMessage(c("&6&lKoTH Scan &8» &7Players: &f" + holders + " &8| &7Total in inventories: &f" + total + " &8| &7Dropped loaded items: &f" + dropped));
    }

    private int countSimilar(ItemStack[] contents, ItemStack needle) {
        if (contents == null) return 0;
        int amount = 0;
        for (ItemStack stack : contents) {
            if (stack != null && stack.isSimilar(needle)) amount += Math.max(1, stack.getAmount());
        }
        return amount;
    }

    private void sendInfo(CommandSender sender) {
        boolean admin = sender.hasPermission("apex.koth.admin");
        sender.sendMessage(c("&8&m─────────────────────────────────"));
        sender.sendMessage(c("&6&l\u2756 APEX KOTH &8\u00BB &eOverview"));
        sender.sendMessage(c(""));

        GameEvent event = plugin.getKothManager().getActiveKoth();
        if (event instanceof KothEvent) {
            KothEvent koth = (KothEvent) event;
            String status = "&a&lACTIVE";
            if (koth.getKothStatus() == KothEvent.KothStatus.CONTESTED) status = "&c&lCONTESTED";
            else if (koth.getKothStatus() == KothEvent.KothStatus.GRACE) status = "&e&lGRACE PERIOD";

            boolean conq = koth.getType() == KothEvent.KothType.CONQUEST;
            boolean citadel = koth.getType() == KothEvent.KothType.CITADEL;
            String modeName;
            if (citadel) modeName = "&6&lCitadel";
            else if (conq) modeName = "&d&lConquest";
            else modeName = "&e&lKing of the Hill";
            String label = citadel ? "Zone" : (conq ? "Zone" : "KoTH");

            sender.sendMessage(c(" &7Mode    &8\u00BB " + modeName));
            sender.sendMessage(c(" &7" + label + "    &8\u00BB &f" + koth.getDisplayName()));
            sender.sendMessage(c(" &7Status  &8\u00BB " + status));
            if (citadel) {
                int topHold = 0;
                for (Integer v : koth.getCitadelProgress().values()) {
                    if (v != null && v > topHold) topHold = v;
                }
                sender.sendMessage(c(" &7Holding &8\u00BB &6" + koth.getCitadelControllerName()));
                sender.sendMessage(c(" &7To win  &8\u00BB &f" + formatKothSecs(koth.getCitadelTimeRemaining())));
                sender.sendMessage(c(" &7Top     &8\u00BB &e" + formatKothSecs(topHold)));
            } else if (conq) {
                int topPts = koth.getConquestPoints().values().stream()
                        .mapToInt(Integer::intValue).max().orElse(0);
                String leader = koth.getConquestPoints().entrySet().stream()
                        .max(java.util.Map.Entry.comparingByValue())
                        .map(e -> koth.getConquestFactionNames().getOrDefault(e.getKey(), "?"))
                        .orElse("None");
                sender.sendMessage(c(" &7Time    &8\u00BB &f" + formatKothSecs(koth.getConquestTimeRemaining()) + " &7left"));
                sender.sendMessage(c(" &7Leader  &8\u00BB &d" + leader + " &8(" + topPts + " &7pts&8)"));
                sender.sendMessage(c(" &7Caps     &8\u00BB &f" + koth.getConquestCapRegions().size() + " &7zones"));
            } else {
                String capper = "None".equalsIgnoreCase(koth.getCapperName()) ? "&7None" : "&6" + koth.getCapperName();
                sender.sendMessage(c(" &7Capping &8\u00BB " + capper));
                int totalHeld = koth.getCurrentCapperTotalSeconds();
                int streak = koth.getCapStreakSeconds();
                int remain = koth.getTimer();
                sender.sendMessage(c(" &7Streak   &8\u00BB &f" + formatKothSecs(streak) + " &8/ &f" + formatKothSecs(koth.getMaxTime())));
                sender.sendMessage(c(" &7Capture &8\u00BB &f" + formatKothSecs(remain) + " &7left"));
                sender.sendMessage(c(" &7Total    &8\u00BB &f" + formatKothSecs(totalHeld) + " &8(&7#2/#3&8)"));
            }
            if (admin) {
                sender.sendMessage(c(" &8WG region: &f" + koth.getRegionName()));
            }
        } else {
            sender.sendMessage(c(" &7Status  &8\u00BB &cInactive"));
            sender.sendMessage(c(" &7Next    &8\u00BB &f" + getNextScheduledKoth()));
        }
        sender.sendMessage(c(""));
        sender.sendMessage(c(" &7Open menu &8\u00BB &f/koth gui"));
        sender.sendMessage(c(" &7Schedule  &8\u00BB &f/koth schedule &8(&7edit with &f/koth schedule gui&8)"));
        if (admin) {
            sender.sendMessage(c(" &7Admin     &8\u00BB &f/koth status"));
            sender.sendMessage(c(" &7Flares    &8\u00BB &f/koth scan &8| &f/koth clearflares <player|*>"));
        }
        sender.sendMessage(c("&8&m─────────────────────────────────"));
    }

    private void sendStatus(CommandSender sender) {
        KothManager km = plugin.getKothManager();
        sender.sendMessage(c("&8&m─────────────────────────────"));
        sender.sendMessage(c("&6&lKoTH Admin Status"));
        sender.sendMessage(c(" &7Snow Region:     &f" + km.getKothRegion()));
        sender.sendMessage(c(" &7End Region:       &f" + km.getEndRegion()));
        sender.sendMessage(c(" &7Dinosaur Region: &f" + km.getDinosaurRegion()));
        sender.sendMessage(c(" &7Conquest Main:   &f" + km.getConquestRegion()));
        sender.sendMessage(c(" &7Conquest Caps:   &f" + km.getConquestCapRegions().size()
                + " &7(" + km.getConquestCaps().size() + " small + main)"));
        sender.sendMessage(c(" &7Conquest Time:   &f" + km.getConquestDurationMinutes() + " min"));
        sender.sendMessage(c(" &7Conquest Spawns: &f" + km.getConquestSpawnPoints().size() + " configured"));
        sender.sendMessage(c(" &7Dinosaur Spawns: &f" + km.getDinosaurSpawnPoints().size() + " configured"));
        sender.sendMessage(c(" &7KoTH Capture:    &f" + km.getCaptureTimeSeconds() + " sec"));
        sender.sendMessage(c(" &7Event Running:   " + (km.isRunning() ? "&a✓ Yes" : "&c✗ No")));
        sender.sendMessage(c(""));
        sender.sendMessage(c("&eAdmin Commands:"));
        sender.sendMessage(c("  &f/koth start [snow|end|dinosaur|conquest] &8— &7Force-start"));
        sender.sendMessage(c("  &f/koth stop               &8— &7Force-stop current event"));
        sender.sendMessage(c("  &f/koth setregion <snow|end|dinosaur|conquest> [region]"));
        sender.sendMessage(c("  &f/koth setconquestspawn add|clear|list|remove <#>"));
        sender.sendMessage(c("  &f/koth setdinosaurspawn add|clear|list|remove <#>"));
        sender.sendMessage(c("  &f/koth setcap add|clear|list|remove <#>"));
        sender.sendMessage(c("  &f/koth editor             &8— &7Interactive editor (zones, names, timing, start/stop)"));
        sender.sendMessage(c("  &f/koth where              &8— &7WG regions at feet"));
        sender.sendMessage(c("  &f/koth schedule gui        &8— &7Edit auto-start times"));
        sender.sendMessage(c("  &f/koth rewards             &8— &7Edit #1/#2/#3 payouts"));
        sender.sendMessage(c("  &f/koth schedule           &8— &7View schedule"));
        sender.sendMessage(c("  &f/koth scan [item|quick|full]  &8— &7Scan held item or KoTH flares"));
        sender.sendMessage(c("  &f/koth clearflares <player|*> &8— &7Remove KoTH Starter flares"));
        sender.sendMessage(c("&8&m─────────────────────────────"));
    }

    private void sendSchedule(CommandSender sender) {
        List<KothManager.KothSchedule> schedules = plugin.getKothManager().getSchedules();

        sender.sendMessage(c("&8&m─────────────────────────────────"));
        sender.sendMessage(c("&6&l\u2756 APEX KOTH &8\u00BB &eSchedule &8(&7CET&8)"));
        sender.sendMessage(c(""));

        if (schedules.isEmpty()) {
            sender.sendMessage(c(" &7No schedules configured."));
        } else {
            schedules.stream().sorted((a, b) -> a.getTime().compareTo(b.getTime())).forEach(schedule -> {
                String time = schedule.getTime().format(DateTimeFormatter.ofPattern("HH:mm"));
                String typeCol;
                if (schedule.getType() == KothEvent.KothType.CITADEL) typeCol = "&6[Citadel]";
                else if (schedule.getType() == KothEvent.KothType.CONQUEST) typeCol = "&d[Conquest]";
                else typeCol = schedule.getHill().scheduleTag();
                sender.sendMessage(c(" &f" + time + " &8\u00BB " + typeCol + " &7" + getDayDisplay(schedule)));
            });
        }
        sender.sendMessage(c(""));
        sender.sendMessage(c(" &7Next &8\u00BB &f" + getNextScheduledKoth()));
        sender.sendMessage(c("&8&m─────────────────────────────────"));
    }

    private void sendNextKoth(CommandSender sender) {
        sender.sendMessage(c("&6&lAPEX KOTH &8\u00BB &7Next event: &f" + getNextScheduledKoth()));
    }

    private String getNextScheduledKoth() {
        List<KothManager.KothSchedule> schedules = plugin.getKothManager().getSchedules();
        if (schedules.isEmpty()) return "No schedules";

        LocalTime now = LocalTime.now(plugin.getKothManager().getScheduleZone());
        LocalTime nextTime = schedules.stream()
                .map(KothManager.KothSchedule::getTime)
                .filter(time -> time.isAfter(now))
                .sorted()
                .findFirst()
                .orElse(schedules.stream().map(KothManager.KothSchedule::getTime).sorted().findFirst().orElse(null));

        if (nextTime == null) return "No schedules";

        String timeStr = nextTime.format(DateTimeFormatter.ofPattern("HH:mm"));
        return (nextTime.isAfter(now)) ? "Today at " + timeStr : "Tomorrow at " + timeStr;
    }

    private String getDayDisplay(KothManager.KothSchedule schedule) {
        int weekdays = schedule.getWeekdayOccurrences();
        int weekends = schedule.getWeekendOccurrences();
        if (weekdays == 5 && weekends == 2) return "Every day";
        if (weekdays == 5 && weekends == 0) return "Weekdays only";
        if (weekdays == 0 && weekends == 2) return "Weekends only";
        return schedule.getDays().stream().map(day -> day.toString().substring(0, 3)).collect(Collectors.joining(", "));
    }

    private void handleDinosaurSpawn(CommandSender sender, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(c("&cPlayers only."));
            return;
        }
        Player sp = (Player) sender;
        KothManager km = plugin.getKothManager();
        String spawnSub = args.length > 1 ? args[1].toLowerCase() : "help";
        switch (spawnSub) {
            case "add":
                km.addDinosaurSpawnPoint(sp.getLocation());
                sp.sendMessage(c("&a✓ Added Dinosaur KoTH spawn &8(#"
                        + km.getDinosaurSpawnPoints().size() + "&8) &aat your location."));
                break;
            case "clear":
                km.clearDinosaurSpawnPoints();
                sp.sendMessage(c("&c✗ Cleared all Dinosaur KoTH spawn points."));
                break;
            case "remove":
                if (args.length < 3) {
                    sp.sendMessage(c("&cUsage: &f/koth setdinosaurspawn remove <#> &7(see list)"));
                    break;
                }
                try {
                    int n = Integer.parseInt(args[2]);
                    List<Location> ptsR = km.getDinosaurSpawnPoints();
                    if (n < 1 || n > ptsR.size()) {
                        sp.sendMessage(c("&cInvalid index. You have &f" + ptsR.size() + " &cspawns."));
                        break;
                    }
                    km.removeDinosaurSpawnPoint(n);
                    sp.sendMessage(c("&a✓ Removed Dinosaur KoTH spawn &f#" + n + "&a."));
                } catch (NumberFormatException ex) {
                    sp.sendMessage(c("&cInvalid number."));
                }
                break;
            case "list":
                List<Location> pts = km.getDinosaurSpawnPoints();
                sp.sendMessage(c("&2&lDinosaur KoTH Spawns &8(" + pts.size() + " configured):"));
                for (int i = 0; i < pts.size(); i++) {
                    Location l = pts.get(i);
                    sp.sendMessage(c("  &8#" + (i + 1) + " &7" + l.getWorld().getName()
                            + " &f" + Math.round(l.getX()) + " " + Math.round(l.getY()) + " " + Math.round(l.getZ())));
                }
                break;
            default:
                sp.sendMessage(c("&7Usage: &f/koth setdinosaurspawn <add|clear|list|remove <#>>"));
        }
    }

    private void handleConquestSpawn(CommandSender sender, String[] args, boolean deprecatedAlias) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(c("&cPlayers only."));
            return;
        }
        if (deprecatedAlias) {
            sender.sendMessage(c("&7Tip: &f/koth setconquestspawn &7is the Conquest-only spawn command."));
        }
        Player sp = (Player) sender;
        KothManager km = plugin.getKothManager();
        String spawnSub = args.length > 1 ? args[1].toLowerCase() : "help";
        switch (spawnSub) {
            case "add":
                km.addConquestSpawnPoint(sp.getLocation());
                sp.sendMessage(c("&a✓ Added Conquest spawn &8(#"
                        + km.getConquestSpawnPoints().size() + "&8) &aat your location."));
                break;
            case "clear":
                km.clearConquestSpawnPoints();
                sp.sendMessage(c("&c✗ Cleared all Conquest spawn points."));
                break;
            case "remove":
                if (args.length < 3) {
                    sp.sendMessage(c("&cUsage: &f/koth setconquestspawn remove <#> &7(see list)"));
                    break;
                }
                try {
                    int n = Integer.parseInt(args[2]);
                    List<Location> ptsR = km.getConquestSpawnPoints();
                    if (n < 1 || n > ptsR.size()) {
                        sp.sendMessage(c("&cInvalid index. You have &f" + ptsR.size() + " &cspawns."));
                        break;
                    }
                    km.removeConquestSpawnPoint(n);
                    sp.sendMessage(c("&a✓ Removed Conquest spawn &f#" + n + "&a."));
                } catch (NumberFormatException ex) {
                    sp.sendMessage(c("&cInvalid number."));
                }
                break;
            case "list":
                List<Location> pts = km.getConquestSpawnPoints();
                sp.sendMessage(c("&5&lConquest Spawns &8(" + pts.size() + " configured):"));
                for (int i = 0; i < pts.size(); i++) {
                    Location l = pts.get(i);
                    sp.sendMessage(c("  &8#" + (i + 1) + " &7" + l.getWorld().getName()
                            + " &f" + Math.round(l.getX()) + " " + Math.round(l.getY()) + " " + Math.round(l.getZ())));
                }
                break;
            default:
                sp.sendMessage(c("&7Usage: &f/koth setconquestspawn <add|clear|list|remove <#>>"));
        }
    }

    private boolean checkPerm(CommandSender sender) {
        if (!sender.hasPermission("apex.koth.admin")) {
            sender.sendMessage(ChatColor.RED + "✗ No permission.");
            return false;
        }
        return true;
    }

    private String c(String text) {
        return ChatColor.translateAlternateColorCodes('&', text);
    }

    private static String formatKothSecs(int seconds) {
        int s = Math.max(0, seconds);
        return (s >= 60) ? (s / 60) + "m " + (s % 60) + "s" : s + "s";
    }
}
