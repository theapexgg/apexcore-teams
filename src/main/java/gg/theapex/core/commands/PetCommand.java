package gg.theapex.core.commands;

import de.tr7zw.changeme.nbtapi.NBTItem;
import gg.theapex.core.ApexCore;
import gg.theapex.core.pets.PetType;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class PetCommand implements CommandExecutor, TabCompleter {

    private final ApexCore plugin;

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
                ItemStack held = p.getItemInHand();
                if (held == null || held.getType() == Material.AIR) {
                    p.sendMessage(ChatUtil.color("&cHold a pet to view info."));
                    return true;
                }
                ItemStack hand = plugin.getPetManager().resolvePetInHand(p);
                if (hand == null) {
                    p.sendMessage(ChatUtil.color("&cHold a pet to view info."));
                    return true;
                }
                NBTItem nbt = new NBTItem(hand);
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
                    sender.sendMessage(ChatUtil.color("&cLion pets were retired in Season 3."));
                    return true;
                }
                int level     = Integer.parseInt(args[3]);
                if (level < 1 || level > 3) throw new IllegalArgumentException();
                ItemStack pet = plugin.getPetManager().createPetItem(type, level);
                if (target.getInventory().firstEmpty() != -1) {
                    target.getInventory().addItem(pet);
                } else {
                    target.getWorld().dropItemNaturally(target.getLocation(), pet);
                }
                target.updateInventory();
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

            gg.theapex.core.pets.PetManager.RepairCounts counts =
                    plugin.getPetManager().repairPlayerPets(target);

            if (counts.total() == 0) {
                sender.sendMessage(ChatUtil.color("&eNo broken pets or unloaded head skins found for "
                        + target.getName() + "."));
                return true;
            }

            sender.sendMessage(ChatUtil.color("&aRepaired &f" + counts.pets()
                    + " &apet(s) &8(&f" + counts.legacy + " &7legacy&8) &aand &f"
                    + counts.heads + " &ahead(s) for &f" + target.getName() + "&a."));
            if (counts.legacy > 0) {
                target.sendMessage(ChatUtil.color("&6&lPET &8» &a" + counts.legacy
                        + " pet item(s) were restored."));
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
