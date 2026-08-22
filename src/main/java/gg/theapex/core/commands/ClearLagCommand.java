package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Egg;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.Item;
import org.bukkit.entity.Snowball;
import org.bukkit.entity.WitherSkull;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class ClearLagCommand implements CommandExecutor, TabCompleter {

    private final ApexCore plugin;
    private BukkitTask task;
    private BukkitTask warningTask;

    public ClearLagCommand(ApexCore plugin) {
        this.plugin = plugin;
        startTask();
    }

    private void startTask() {
        if (task != null) task.cancel();
        if (warningTask != null) warningTask.cancel();
        if (!plugin.getConfig().getBoolean("clearlag.enabled", true)) return;
        long intervalSeconds = Math.max(30, plugin.getConfig().getInt("clearlag.interval-seconds", 300));
        long interval = intervalSeconds * 20L;
        task = Bukkit.getScheduler().runTaskTimer(plugin, () -> scheduleAutomaticClear(intervalSeconds), interval, interval);
    }

    private void scheduleAutomaticClear(long intervalSeconds) {
        int warnSeconds = plugin.getConfig().getInt("clearlag.warning-seconds-before", 10);
        warnSeconds = (int) Math.max(0, Math.min(warnSeconds, intervalSeconds - 5));
        if (warnSeconds <= 0) {
            runClear(null, false);
            return;
        }
        Bukkit.broadcastMessage(ChatUtil.color("&7Ground items will be removed in &6" + warnSeconds + " &7seconds!"));
        warningTask = Bukkit.getScheduler().runTaskLater(plugin, () -> runClear(null, false), warnSeconds * 20L);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("apex.admin.clearlag") && !sender.hasPermission("apex.admin")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("now")) {
            int removed = runClear(sender, true);
            sender.sendMessage(ChatUtil.color("&7Cleared &f" + removed + " entities&7."));
            return true;
        }
        if (args[0].equalsIgnoreCase("reload")) {
            plugin.reloadConfig();
            startTask();
            sender.sendMessage(ChatUtil.color("&7Reloaded."));
            return true;
        }
        sender.sendMessage(ChatUtil.color("&cUsage: /clearlag [now|reload]"));
        return true;
    }

    private int runClear(CommandSender sender, boolean manual) {
        Set<String> excludedWorlds = new HashSet<>();
        List<String> configured = plugin.getConfig().getStringList("clearlag.excluded-worlds");
        for (String name : configured) excludedWorlds.add(name.toLowerCase());

        int removed = 0;
        for (World world : Bukkit.getWorlds()) {
            if (excludedWorlds.contains(world.getName().toLowerCase())) continue;
            for (Entity entity : world.getEntities()) {
                if (!shouldClear(entity, manual)) continue;
                entity.remove();
                removed++;
            }
        }
        if (!manual && removed > 0 && plugin.getConfig().getBoolean("clearlag.broadcast", true)) {
            Bukkit.broadcastMessage(ChatUtil.color("&7Cleared &f" + removed + "&7 entities."));
        }
        return removed;
    }

    private boolean shouldClear(Entity entity, boolean manual) {
        if (entity == null || entity.isDead()) return false;

        if (entity instanceof Item) {
            if (!plugin.getConfig().getBoolean("clearlag.remove-dropped-items", true)) return false;
            if (!manual && isTooYoung(entity)) return false;
            ItemStack stack = ((Item) entity).getItemStack();
            if (isProtectedItem(stack)) return false;
            return true;
        }
        if (entity instanceof ExperienceOrb) {
            if (!plugin.getConfig().getBoolean("clearlag.remove-xp-orbs", true)) return false;
            return manual || !isTooYoung(entity);
        }
        if (isRemovableProjectile(entity)) {
            return plugin.getConfig().getBoolean("clearlag.remove-projectiles", true);
        }
        if (plugin.getConfig().getBoolean("clearlag.remove-hostile-mobs", false)) {
            EntityType type = entity.getType();
            return type == EntityType.ZOMBIE || type == EntityType.SKELETON || type == EntityType.CREEPER
                    || type == EntityType.SPIDER || type == EntityType.ENDERMAN || type == EntityType.SILVERFISH
                    || type == EntityType.CAVE_SPIDER || type == EntityType.WITCH || type == EntityType.BLAZE
                    || type == EntityType.MAGMA_CUBE || type == EntityType.SLIME || type == EntityType.PIG_ZOMBIE;
        }
        return false;
    }

    /**
     * Only sweeps projectiles that pile up as litter (e.g. arrows stuck in blocks) rather than
     * ones tied to an active player action. Ender pearls and splash potions are deliberately
     * excluded even though they're technically projectiles: they despawn on impact within a
     * second or two on their own and are core combat mechanics (pearl clutches, combat pots),
     * so there's no lag upside to risking a mid-flight PvP moment. Fishing hooks are excluded
     * for the same reason — removing one breaks the owning player's fishing rod.
     */
    private boolean isRemovableProjectile(Entity entity) {
        return entity instanceof Arrow || entity instanceof Snowball || entity instanceof Egg
                || entity instanceof Fireball || entity instanceof WitherSkull;
    }

    private boolean isTooYoung(Entity entity) {
        int minAgeSeconds = plugin.getConfig().getInt("clearlag.min-item-age-seconds", 10);
        if (minAgeSeconds <= 0) return false;
        return entity.getTicksLived() < (minAgeSeconds * 20);
    }

    private boolean isProtectedItem(ItemStack stack) {
        if (stack == null || stack.getType() == Material.AIR) return false;
        if (!plugin.getConfig().getBoolean("clearlag.protect-named-items", true)) return false;
        if (!stack.hasItemMeta()) return false;
        ItemMeta meta = stack.getItemMeta();
        return meta.hasDisplayName() || (meta.hasLore() && !meta.getLore().isEmpty());
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> out = new ArrayList<String>();
            String p = args[0].toLowerCase();
            for (String o : Arrays.asList("now", "reload")) {
                if (o.startsWith(p)) out.add(o);
            }
            return out;
        }
        return Collections.emptyList();
    }
}
