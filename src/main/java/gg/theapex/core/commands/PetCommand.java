package gg.theapex.core.commands;

import de.tr7zw.changeme.nbtapi.NBTItem;
import gg.theapex.core.ApexCore;
import gg.theapex.core.pets.PetType;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class PetCommand implements CommandExecutor, TabCompleter {

    private final ApexCore plugin;
    private static final Pattern LEVEL_PATTERN = Pattern.compile("(?i)lvl\\s*(\\d+)");
    private static final Pattern LORE_LEVEL_PATTERN = Pattern.compile("(?i)level:\\s*(\\d+)");
    private static final Pattern DURABILITY_PATTERN = Pattern.compile("(?i)durability:\\s*(\\d+)\\s*/");

    public PetCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {

        if (args.length == 0) {
            if (sender.hasPermission("apex.admin.pets")) sendAdminHelp(sender);
            else sendPlayerHelp(sender);
            return true;
        }

        String sub = args[0].toLowerCase();

        // ── Player commands ───────────────────────────────────────────────────

        switch (sub) {
            case "upgrade":
                if (!(sender instanceof Player)) {
                    sender.sendMessage("Console cannot upgrade pets.");
                    return true;
                }
                plugin.getPetUpgradeGUI().openUpgradeGUI((Player) sender);
                return true;
            case "repair":
                if (!(sender instanceof Player)) {
                    sender.sendMessage("Console cannot repair pets.");
                    return true;
                }
                plugin.getPetRepairGUI().open((Player) sender);
                return true;
            case "info":
                if (!(sender instanceof Player)) return true;
                Player p = (Player) sender;
                ItemStack hand = p.getItemInHand();
                if (hand == null || hand.getType() == Material.AIR) {
                    p.sendMessage(ChatUtil.color("&cHold a pet to view info."));
                    return true;
                }
                NBTItem nbt = new NBTItem(hand);
                if (!nbt.hasKey("apex_pet")) {
                    p.sendMessage(ChatUtil.color("&cThat is not a pet."));
                    return true;
                }
                PetType type = PetType.valueOf(nbt.getString("apex_pet"));
                int level = nbt.getInteger("apex_pet_lvl");
                int maxUses = type.getMaxUses(level);
                int curUses = nbt.hasKey("apex_pet_uses") ? nbt.getInteger("apex_pet_uses") : maxUses;
                boolean broken = curUses <= 0;

                p.sendMessage(ChatUtil.color("&8[&6&lPET INFO&8]"));
                p.sendMessage(ChatUtil.color(" &7Type: &f" + type.name()));
                p.sendMessage(ChatUtil.color(" &7Level: &f" + level + " / 3"));
                p.sendMessage(ChatUtil.color(" " + type.getDescription(level)));
                p.sendMessage(ChatUtil.color(" &7Cooldown: &f" + type.getCooldownSeconds(level) + "s"));

                if (broken) {
                    p.sendMessage(ChatUtil.color(" &c&lBROKEN &8- Repair: &6$" + String.format("%,d", type.getRepairCost(level))));
                } else {
                    String durColor = curUses <= (int) (maxUses * 0.25) ? "&c"
                            : curUses <= (int) (maxUses * 0.50) ? "&e" : "&a";
                    p.sendMessage(ChatUtil.color(" &7Durability: " + durColor + curUses + " &8/ &f" + maxUses));
                }

                long cdLeft = plugin.getPetManager().getCooldownLeft(p, type);
                if (cdLeft > 0)
                    p.sendMessage(ChatUtil.color(" &cCooldown: &l" + cdLeft + "s remaining"));
                return true;
        }

        // ── Admin commands ────────────────────────────────────────────────────

        if (!sender.hasPermission("apex.admin.pets")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }

        if (sub.equals("give")) {
            if (args.length < 4) {
                sender.sendMessage(ChatUtil.color("&cUsage: /pet give <player> <RHINO|CHEETAH|CAGE> <1-3>"));
                return true;
            }
            Player target = Bukkit.getPlayer(args[1]);
            if (target == null) { sender.sendMessage(ChatUtil.color("&cPlayer not found.")); return true; }
            try {
                PetType type  = PetType.valueOf(args[2].toUpperCase());
                if (type == PetType.LION) {
                    sender.sendMessage(ChatUtil.color("&cThe Lion Pet is retired this season and cannot be given."));
                    return true;
                }
                int level     = Integer.parseInt(args[3]);
                if (level < 1 || level > 3) throw new IllegalArgumentException();
                ItemStack pet = plugin.getPetManager().createPetItem(type, level);
                target.getInventory().addItem(pet);
                sender.sendMessage(ChatUtil.color("&aGave Level " + level + " " + type.name() + " Pet to " + target.getName() + "."));
                target.sendMessage(ChatUtil.color("&6&lPET &8» &aYou received a &lLvl " + level + " " + type.name() + " Pet&a!"));
            } catch (Exception e) {
                sender.sendMessage(ChatUtil.color("&cInvalid type or level."));
            }
            return true;
        }

        if (sub.equals("clearcooldown")) {
            if (args.length < 2) { sender.sendMessage(ChatUtil.color("&cUsage: /pet clearcooldown <player>")); return true; }
            Player target = Bukkit.getPlayer(args[1]);
            if (target == null) { sender.sendMessage(ChatUtil.color("&cPlayer not found.")); return true; }
            plugin.getPetManager().clearCooldowns(target);
            sender.sendMessage(ChatUtil.color("&aCleared all pet cooldowns for " + target.getName() + "."));
            return true;
        }

        if (sub.equals("fixheld") || sub.equals("migrate")) {
            if (args.length < 2) {
                sender.sendMessage(ChatUtil.color("&cUsage: /pet " + sub + " <player>"));
                return true;
            }

            Player target = Bukkit.getPlayer(args[1]);
            if (target == null) {
                sender.sendMessage(ChatUtil.color("&cPlayer not found."));
                return true;
            }

            int fixed = 0;
            int unreadable = 0;

            ItemStack[] contents = target.getInventory().getContents();
            for (int i = 0; i < contents.length; i++) {
                ItemStack item = contents[i];
                if (!isLegacyPetLookalike(item)) continue;

                ItemStack migrated = migrateLegacyPet(item);
                if (migrated == null) {
                    unreadable++;
                    continue;
                }
                contents[i] = migrated;
                fixed++;
            }
            target.getInventory().setContents(contents);
            target.updateInventory();

            if (fixed == 0 && unreadable == 0) {
                sender.sendMessage(ChatUtil.color("&eNo legacy/corrupted pet lookalikes found in " + target.getName() + "'s inventory."));
                return true;
            }

            sender.sendMessage(ChatUtil.color("&aMigrated &f" + fixed + " &alegacy pet item(s) for &f" + target.getName() + "&a."));
            if (unreadable > 0) {
                sender.sendMessage(ChatUtil.color("&eSkipped &f" + unreadable + " &eitem(s) with unreadable pet type/level."));
            }
            if (fixed > 0) {
                target.sendMessage(ChatUtil.color("&6&lPET &8» &a" + fixed + " pet item(s) were repaired by staff."));
            }
            return true;
        }

        sendAdminHelp(sender);
        return true;
    }

    private void sendPlayerHelp(CommandSender s) {
        s.sendMessage(ChatUtil.color("&6&lPET COMMANDS"));
        s.sendMessage(ChatUtil.color(" &e/pet upgrade &8- &7Upgrade held pet"));
        s.sendMessage(ChatUtil.color(" &e/pet repair  &8- &7Repair broken pet (costs money)"));
        s.sendMessage(ChatUtil.color(" &e/pet info    &8- &7View held pet stats"));
    }

    private void sendAdminHelp(CommandSender s) {
        sendPlayerHelp(s);
        s.sendMessage(ChatUtil.color(" &e/pet give <player> <type> <level>"));
        s.sendMessage(ChatUtil.color(" &e/pet clearcooldown <player>"));
        s.sendMessage(ChatUtil.color(" &e/pet fixheld <player>"));
    }

    private boolean isLegacyPetLookalike(ItemStack item) {
        if (item == null || item.getType() == Material.AIR || item.getType() != Material.SKULL_ITEM) return false;
        try {
            if (new NBTItem(item).hasKey("apex_pet")) return false;
        } catch (Exception ignored) {
        }

        ItemMeta meta = item.getItemMeta();
        if (meta == null) return false;

        if (meta.hasLore() && meta.getLore() != null) {
            for (String line : meta.getLore()) {
                String plain = ChatColor.stripColor(line);
                if (plain != null && plain.trim().equalsIgnoreCase("Combat Pet")) {
                    return true;
                }
            }
        }

        if (meta.hasDisplayName()) {
            String name = ChatColor.stripColor(meta.getDisplayName());
            if (name != null) {
                String lower = name.toLowerCase();
                return lower.contains(" pet ") && lower.contains("lvl");
            }
        }

        return false;
    }

    private ItemStack migrateLegacyPet(ItemStack item) {
        if (!isLegacyPetLookalike(item)) return null;

        PetType type = parseType(item);
        Integer level = parseLevel(item);
        if (type == null || level == null) return null;

        int clampedLevel = Math.max(1, Math.min(3, level));
        int maxUses = type.getMaxUses(clampedLevel);
        int uses = parseUses(item, maxUses);

        return plugin.getPetManager().createPetItem(type, clampedLevel, uses);
    }

    private PetType parseType(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null || !meta.hasDisplayName()) return null;
        String display = ChatColor.stripColor(meta.getDisplayName());
        if (display == null) return null;
        String upper = display.toUpperCase();

        for (PetType type : PetType.values()) {
            if (upper.contains(type.name() + " PET")) {
                return type;
            }
        }
        return null;
    }

    private Integer parseLevel(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return null;

        if (meta.hasDisplayName()) {
            String display = ChatColor.stripColor(meta.getDisplayName());
            if (display != null) {
                Matcher m = LEVEL_PATTERN.matcher(display);
                if (m.find()) {
                    try {
                        return Integer.parseInt(m.group(1));
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        }

        if (meta.hasLore() && meta.getLore() != null) {
            for (String line : meta.getLore()) {
                String plain = ChatColor.stripColor(line);
                if (plain == null) continue;
                Matcher m = LORE_LEVEL_PATTERN.matcher(plain);
                if (m.find()) {
                    try {
                        return Integer.parseInt(m.group(1));
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        }

        return null;
    }

    private int parseUses(ItemStack item, int defaultUses) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null || !meta.hasLore() || meta.getLore() == null) {
            return defaultUses;
        }

        List<String> lore = meta.getLore();
        for (String line : lore) {
            String plain = ChatColor.stripColor(line);
            if (plain == null) continue;

            Matcher m = DURABILITY_PATTERN.matcher(plain);
            if (m.find()) {
                try {
                    int parsed = Integer.parseInt(m.group(1));
                    return Math.max(0, Math.min(defaultUses, parsed));
                } catch (NumberFormatException ignored) {
                }
            }
        }

        for (String line : lore) {
            String plain = ChatColor.stripColor(line);
            if (plain != null && plain.toUpperCase().contains("BROKEN")) {
                return 0;
            }
        }

        return defaultUses;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> subs = new ArrayList<String>(Arrays.asList("upgrade", "repair", "info"));
            if (sender.hasPermission("apex.admin.pets")) {
                subs.addAll(Arrays.asList("give", "clearcooldown", "fixheld", "migrate"));
            }
            return filter(args[0], subs);
        }
        if (args.length == 2) {
            String sub = args[0].toLowerCase();
            if (sub.equals("give") || sub.equals("clearcooldown") || sub.equals("fixheld") || sub.equals("migrate")) {
                return matchPlayers(args[1]);
            }
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("give")) {
            List<String> out = new ArrayList<String>();
            String p = args[2].toUpperCase();
            for (PetType type : PetType.values()) {
                if (type.name().startsWith(p)) out.add(type.name());
            }
            return out;
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("give")) {
            return filter(args[3], Arrays.asList("1", "2", "3"));
        }
        return Collections.emptyList();
    }

    private List<String> filter(String prefix, List<String> options) {
        List<String> out = new ArrayList<String>();
        String p = prefix == null ? "" : prefix.toLowerCase();
        for (String o : options) {
            if (o.toLowerCase().startsWith(p)) out.add(o);
        }
        return out;
    }

    private List<String> matchPlayers(String prefix) {
        List<String> out = new ArrayList<String>();
        String p = prefix == null ? "" : prefix.toLowerCase();
        for (Player pl : Bukkit.getOnlinePlayers()) {
            if (pl.getName().toLowerCase().startsWith(p)) out.add(pl.getName());
        }
        return out;
    }
}
