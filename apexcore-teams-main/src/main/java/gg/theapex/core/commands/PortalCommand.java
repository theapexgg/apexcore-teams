package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.tasks.RegionPortalTask;
import gg.theapex.core.tasks.RegionPortalTask.Portal;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Admin-only tool for managing WorldGuard-region portals.
 *
 * {@code /portal list}                                  — show all portals
 * {@code /portal create <id>}                            — register a new portal id
 * {@code /portal delete <id>}                            — remove a portal
 * {@code /portal enter <id> add|remove <region>}         — edit trigger-region list
 * {@code /portal dest <id>}                              — set destination = your feet
 * {@code /portal spawn <id>}                             — destination = SpawnManager spawn
 * {@code /portal msg <id> <display|subtitle> <text...>}  — edit on-teleport text
 * {@code /portal sound <id> <SOUND_ENUM>}                — set teleport sound
 * {@code /portal effect <id> <NONE|END|SPAWN>}           — visual effect preset
 * {@code /portal tp <id>}                                — test-TP to a portal's destination
 * {@code /portal reload}                                 — reload config.yml
 */
public class PortalCommand implements CommandExecutor, TabCompleter {

    private static final String PREFIX = ChatColor.GOLD + "" + ChatColor.BOLD + "APEX " + ChatColor.DARK_GRAY + "\u00BB " + ChatColor.GRAY;

    private final ApexCore plugin;

    public PortalCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission("apex.admin")) {
            sender.sendMessage(PREFIX + ChatColor.RED + "No permission.");
            return true;
        }
        RegionPortalTask mgr = plugin.getRegionPortalTask();
        if (mgr == null) {
            sender.sendMessage(PREFIX + ChatColor.RED + "Portal system not initialised.");
            return true;
        }

        if (args.length == 0) { sendHelp(sender); return true; }
        String sub = args[0].toLowerCase(Locale.ROOT);

        switch (sub) {
            case "list":   return handleList(sender, mgr);
            case "reload": return handleReload(sender, mgr);
            case "create": return handleCreate(sender, mgr, args);
            case "delete":
            case "remove": return handleDelete(sender, mgr, args);
            case "enter":  return handleEnter(sender, mgr, args);
            case "dest":
            case "destination": return handleDest(sender, mgr, args);
            case "spawn":  return handleSpawn(sender, mgr, args);
            case "msg":
            case "message": return handleMsg(sender, mgr, args);
            case "sound":  return handleSound(sender, mgr, args);
            case "effect": return handleEffect(sender, mgr, args);
            case "tp":     return handleTp(sender, mgr, args);
            default: sendHelp(sender); return true;
        }
    }

    // ── Handlers ──────────────────────────────────────────────────────────────

    private boolean handleList(CommandSender s, RegionPortalTask mgr) {
        s.sendMessage(ChatColor.DARK_GRAY + ChatColor.STRIKETHROUGH.toString() + "                                                ");
        s.sendMessage("  " + ChatColor.GOLD + ChatColor.BOLD + "APEX PORTALS " + ChatColor.GRAY + "(" + mgr.getPortals().size() + ")");
        s.sendMessage("");
        if (mgr.getPortals().isEmpty()) {
            s.sendMessage(ChatColor.GRAY + "  No portals configured. Use " + ChatColor.YELLOW + "/portal create <id>" + ChatColor.GRAY + ".");
        } else {
            for (Portal p : mgr.getPortals().values()) {
                String dest;
                if (p.useSpawn) {
                    dest = ChatColor.AQUA + "SPAWN";
                } else if (p.destination != null && p.destination.getWorld() != null) {
                    dest = ChatColor.WHITE + p.destination.getWorld().getName()
                            + ChatColor.GRAY + " (" + (int) p.destination.getX() + ", "
                            + (int) p.destination.getY() + ", " + (int) p.destination.getZ() + ")";
                } else {
                    dest = ChatColor.RED + "<unset>";
                }
                s.sendMessage("  " + ChatColor.YELLOW + p.id + ChatColor.DARK_GRAY + " \u2192 " + dest);
                s.sendMessage("    " + ChatColor.GRAY + "regions: " + ChatColor.WHITE + String.join(", ", p.enterRegions));
            }
        }
        s.sendMessage(ChatColor.DARK_GRAY + ChatColor.STRIKETHROUGH.toString() + "                                                ");
        return true;
    }

    private boolean handleReload(CommandSender s, RegionPortalTask mgr) {
        plugin.reloadConfig();
        mgr.reload();
        s.sendMessage(PREFIX + ChatColor.GREEN + "Reloaded " + mgr.getPortals().size() + " portal(s) from config.yml.");
        return true;
    }

    private boolean handleCreate(CommandSender s, RegionPortalTask mgr, String[] args) {
        if (args.length < 2) { s.sendMessage(PREFIX + ChatColor.RED + "Usage: /portal create <id>"); return true; }
        Portal p = mgr.createPortal(args[1]);
        if (p == null) { s.sendMessage(PREFIX + ChatColor.RED + "A portal with that id already exists."); return true; }
        mgr.save();
        s.sendMessage(PREFIX + ChatColor.GREEN + "Created portal " + ChatColor.YELLOW + p.id
                + ChatColor.GRAY + ". Now add enter regions + a destination.");
        return true;
    }

    private boolean handleDelete(CommandSender s, RegionPortalTask mgr, String[] args) {
        if (args.length < 2) { s.sendMessage(PREFIX + ChatColor.RED + "Usage: /portal delete <id>"); return true; }
        if (!mgr.deletePortal(args[1])) {
            s.sendMessage(PREFIX + ChatColor.RED + "No portal with that id.");
            return true;
        }
        mgr.save();
        s.sendMessage(PREFIX + ChatColor.GREEN + "Deleted portal " + ChatColor.YELLOW + args[1] + ChatColor.GRAY + ".");
        return true;
    }

    private boolean handleEnter(CommandSender s, RegionPortalTask mgr, String[] args) {
        if (args.length < 4) {
            s.sendMessage(PREFIX + ChatColor.RED + "Usage: /portal enter <id> add|remove <region>");
            return true;
        }
        Portal p = mgr.getPortal(args[1]);
        if (p == null) { s.sendMessage(PREFIX + ChatColor.RED + "No portal with that id."); return true; }
        String op = args[2].toLowerCase(Locale.ROOT);
        String region = args[3].toLowerCase(Locale.ROOT);

        if (op.equals("add")) {
            if (!p.enterRegions.add(region)) {
                s.sendMessage(PREFIX + ChatColor.YELLOW + "Region already in list.");
            } else {
                mgr.save();
                s.sendMessage(PREFIX + ChatColor.GREEN + "Added region " + ChatColor.WHITE + region
                        + ChatColor.GRAY + " to " + ChatColor.YELLOW + p.id);
            }
        } else if (op.equals("remove") || op.equals("del")) {
            if (!p.enterRegions.remove(region)) {
                s.sendMessage(PREFIX + ChatColor.YELLOW + "Region not in list.");
            } else {
                mgr.save();
                s.sendMessage(PREFIX + ChatColor.GREEN + "Removed region " + ChatColor.WHITE + region
                        + ChatColor.GRAY + " from " + ChatColor.YELLOW + p.id);
            }
        } else {
            s.sendMessage(PREFIX + ChatColor.RED + "Usage: /portal enter <id> add|remove <region>");
        }
        return true;
    }

    private boolean handleDest(CommandSender s, RegionPortalTask mgr, String[] args) {
        if (!(s instanceof Player)) { s.sendMessage(PREFIX + ChatColor.RED + "Run in-game."); return true; }
        if (args.length < 2) { s.sendMessage(PREFIX + ChatColor.RED + "Usage: /portal dest <id>"); return true; }
        Portal p = mgr.getPortal(args[1]);
        if (p == null) { s.sendMessage(PREFIX + ChatColor.RED + "No portal with that id."); return true; }

        Player pl = (Player) s;
        p.setDestination(pl.getLocation());
        mgr.save();
        Location d = p.destination;
        s.sendMessage(PREFIX + ChatColor.GREEN + "Destination for " + ChatColor.YELLOW + p.id
                + ChatColor.GRAY + " set to " + ChatColor.WHITE
                + (d.getWorld() != null ? d.getWorld().getName() : "?")
                + " (" + (int) d.getX() + ", " + (int) d.getY() + ", " + (int) d.getZ() + ")");
        return true;
    }

    private boolean handleSpawn(CommandSender s, RegionPortalTask mgr, String[] args) {
        if (args.length < 2) { s.sendMessage(PREFIX + ChatColor.RED + "Usage: /portal spawn <id>"); return true; }
        Portal p = mgr.getPortal(args[1]);
        if (p == null) { s.sendMessage(PREFIX + ChatColor.RED + "No portal with that id."); return true; }
        p.setSpawnDestination();
        mgr.save();
        s.sendMessage(PREFIX + ChatColor.GREEN + "Portal " + ChatColor.YELLOW + p.id
                + ChatColor.GRAY + " will now route to the SpawnManager spawn.");
        return true;
    }

    private boolean handleMsg(CommandSender s, RegionPortalTask mgr, String[] args) {
        if (args.length < 4) {
            s.sendMessage(PREFIX + ChatColor.RED + "Usage: /portal msg <id> <display|subtitle> <text>");
            return true;
        }
        Portal p = mgr.getPortal(args[1]);
        if (p == null) { s.sendMessage(PREFIX + ChatColor.RED + "No portal with that id."); return true; }

        String field = args[2].toLowerCase(Locale.ROOT);
        StringBuilder text = new StringBuilder();
        for (int i = 3; i < args.length; i++) {
            if (i > 3) text.append(' ');
            text.append(args[i]);
        }

        if (field.equals("display")) {
            p.display = text.toString();
        } else if (field.equals("subtitle") || field.equals("sub")) {
            p.subtitle = text.toString();
        } else {
            s.sendMessage(PREFIX + ChatColor.RED + "Field must be: display | subtitle");
            return true;
        }
        mgr.save();
        s.sendMessage(PREFIX + ChatColor.GREEN + "Updated " + field + " for " + ChatColor.YELLOW + p.id);
        return true;
    }

    private boolean handleSound(CommandSender s, RegionPortalTask mgr, String[] args) {
        if (args.length < 3) { s.sendMessage(PREFIX + ChatColor.RED + "Usage: /portal sound <id> <SOUND>"); return true; }
        Portal p = mgr.getPortal(args[1]);
        if (p == null) { s.sendMessage(PREFIX + ChatColor.RED + "No portal with that id."); return true; }
        try {
            p.sound = Sound.valueOf(args[2].toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            s.sendMessage(PREFIX + ChatColor.RED + "Unknown sound: " + args[2]);
            return true;
        }
        mgr.save();
        s.sendMessage(PREFIX + ChatColor.GREEN + "Sound for " + ChatColor.YELLOW + p.id
                + ChatColor.GRAY + " set to " + ChatColor.WHITE + p.sound.name());
        return true;
    }

    private boolean handleEffect(CommandSender s, RegionPortalTask mgr, String[] args) {
        if (args.length < 3) { s.sendMessage(PREFIX + ChatColor.RED + "Usage: /portal effect <id> <NONE|END|SPAWN>"); return true; }
        Portal p = mgr.getPortal(args[1]);
        if (p == null) { s.sendMessage(PREFIX + ChatColor.RED + "No portal with that id."); return true; }
        try {
            p.effect = RegionPortalTask.PortalEffect.valueOf(args[2].toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            s.sendMessage(PREFIX + ChatColor.RED + "Effect must be: NONE | END | SPAWN");
            return true;
        }
        mgr.save();
        s.sendMessage(PREFIX + ChatColor.GREEN + "Effect for " + ChatColor.YELLOW + p.id
                + ChatColor.GRAY + " set to " + ChatColor.WHITE + p.effect.name());
        return true;
    }

    private boolean handleTp(CommandSender s, RegionPortalTask mgr, String[] args) {
        if (!(s instanceof Player)) { s.sendMessage(PREFIX + ChatColor.RED + "Run in-game."); return true; }
        if (args.length < 2) { s.sendMessage(PREFIX + ChatColor.RED + "Usage: /portal tp <id>"); return true; }
        Portal p = mgr.getPortal(args[1]);
        if (p == null) { s.sendMessage(PREFIX + ChatColor.RED + "No portal with that id."); return true; }

        Location dest = p.useSpawn
                ? (plugin.getSpawnManager() != null ? plugin.getSpawnManager().getSpawnLocation() : null)
                : p.destination;

        if (dest == null || dest.getWorld() == null) {
            s.sendMessage(PREFIX + ChatColor.RED + "Portal has no valid destination.");
            return true;
        }
        ((Player) s).teleport(dest);
        s.sendMessage(PREFIX + ChatColor.GREEN + "Teleported to " + ChatColor.YELLOW + p.id + ChatColor.GRAY + " destination.");
        return true;
    }

    private void sendHelp(CommandSender s) {
        s.sendMessage(ChatColor.DARK_GRAY + ChatColor.STRIKETHROUGH.toString() + "                                                ");
        s.sendMessage("  " + ChatColor.GOLD + ChatColor.BOLD + "PORTAL ADMIN");
        s.sendMessage("");
        s.sendMessage(ChatColor.YELLOW + "  /portal list");
        s.sendMessage(ChatColor.YELLOW + "  /portal create " + ChatColor.GRAY + "<id>");
        s.sendMessage(ChatColor.YELLOW + "  /portal delete " + ChatColor.GRAY + "<id>");
        s.sendMessage(ChatColor.YELLOW + "  /portal enter " + ChatColor.GRAY + "<id> add|remove <region>");
        s.sendMessage(ChatColor.YELLOW + "  /portal dest " + ChatColor.GRAY + "<id>  " + ChatColor.DARK_GRAY + "(sets to your feet)");
        s.sendMessage(ChatColor.YELLOW + "  /portal spawn " + ChatColor.GRAY + "<id>  " + ChatColor.DARK_GRAY + "(routes to SpawnManager)");
        s.sendMessage(ChatColor.YELLOW + "  /portal msg " + ChatColor.GRAY + "<id> <display|subtitle> <text>");
        s.sendMessage(ChatColor.YELLOW + "  /portal sound " + ChatColor.GRAY + "<id> <SOUND>");
        s.sendMessage(ChatColor.YELLOW + "  /portal effect " + ChatColor.GRAY + "<id> <NONE|END|SPAWN>");
        s.sendMessage(ChatColor.YELLOW + "  /portal tp " + ChatColor.GRAY + "<id>");
        s.sendMessage(ChatColor.YELLOW + "  /portal reload");
        s.sendMessage(ChatColor.DARK_GRAY + ChatColor.STRIKETHROUGH.toString() + "                                                ");
    }

    // ── Tab completion ────────────────────────────────────────────────────────

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] args) {
        List<String> out = new ArrayList<String>();
        RegionPortalTask mgr = plugin.getRegionPortalTask();
        if (mgr == null) return out;

        if (args.length == 1) {
            out.addAll(Arrays.asList("list", "create", "delete", "enter", "dest", "spawn",
                    "msg", "sound", "effect", "tp", "reload"));
        } else if (args.length == 2) {
            out.addAll(mgr.getPortals().keySet());
        } else if (args.length == 3) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if (sub.equals("enter")) out.addAll(Arrays.asList("add", "remove"));
            else if (sub.equals("msg")) out.addAll(Arrays.asList("display", "subtitle"));
            else if (sub.equals("effect")) out.addAll(Arrays.asList("NONE", "END", "SPAWN"));
        }

        String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(v -> !v.toLowerCase(Locale.ROOT).startsWith(prefix));
        return out;
    }
}
