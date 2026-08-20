package gg.theapex.core.listeners;



import gg.theapex.core.ApexCore;

import gg.theapex.core.utils.ExperienceManager;

import gg.theapex.core.utils.XPBottleUtil;

import org.bukkit.Bukkit;

import org.bukkit.ChatColor;

import org.bukkit.Material;

import org.bukkit.Sound;

import org.bukkit.entity.Player;

import org.bukkit.entity.ThrownExpBottle;

import org.bukkit.event.Event;

import org.bukkit.event.EventHandler;

import org.bukkit.event.EventPriority;

import org.bukkit.event.Listener;

import org.bukkit.event.block.Action;

import org.bukkit.event.entity.ProjectileLaunchEvent;

import org.bukkit.event.player.PlayerInteractEvent;

import org.bukkit.inventory.ItemStack;



import java.util.Map;

import java.util.Set;

import java.util.UUID;

import java.util.concurrent.ConcurrentHashMap;



/**

 * Redeems XP bottles on right-click:

 * <ul>

 *   <li>/withdrawxp notes — one bottle, stored levels</li>

 *   <li>Plain shop/crate {@link Material#EXP_BOTTLE} stacks — entire stack, vanilla XP per bottle (3–11 each)</li>

 * </ul>

 */

public class XPBottleListener implements Listener {



    private final ApexCore plugin;

    private final Map<UUID, PendingRedeem> pendingRedeem = new ConcurrentHashMap<>();

    /** 1.8 can fire PlayerInteractEvent twice per click on some blocks. */

    private final Set<UUID> processedThisTick = ConcurrentHashMap.newKeySet();



    public XPBottleListener(ApexCore plugin) {

        this.plugin = plugin;

    }



    @EventHandler(priority = EventPriority.LOWEST)

    public void onBottleUse(PlayerInteractEvent event) {

        Action action = event.getAction();

        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {

            return;

        }



        Player player = event.getPlayer();

        UUID uuid = player.getUniqueId();



        if (processedThisTick.contains(uuid)) {

            return;

        }

        processedThisTick.add(uuid);

        Bukkit.getScheduler().runTaskLater(plugin, () -> processedThisTick.remove(uuid), 2L);



        ItemStack item = event.getItem();

        if (item == null || item.getType() == Material.AIR) {

            item = player.getItemInHand();

        }



        PendingRedeem pending = resolvePending(item, player);

        if (pending == null) {

            return;

        }



        event.setCancelled(true);

        event.setUseItemInHand(Event.Result.DENY);

        if (action == Action.RIGHT_CLICK_BLOCK) {

            event.setUseInteractedBlock(Event.Result.DENY);

        }



        pendingRedeem.put(uuid, pending);

        Bukkit.getScheduler().runTask(plugin, () -> redeemFromHand(player, pending));

        Bukkit.getScheduler().runTaskLater(plugin, () -> {

            PendingRedeem current = pendingRedeem.get(uuid);

            if (current == pending) {

                pendingRedeem.remove(uuid);

            }

        }, 5L);

    }



    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)

    public void onCustomBottleThrow(ProjectileLaunchEvent event) {

        if (!(event.getEntity() instanceof ThrownExpBottle)) {

            return;

        }

        if (!(event.getEntity().getShooter() instanceof Player)) {

            return;

        }



        Player player = (Player) event.getEntity().getShooter();

        PendingRedeem pending = pendingRedeem.remove(player.getUniqueId());

        if (pending == null) {

            return;

        }



        event.setCancelled(true);

        event.getEntity().remove();

        if (consumeForPending(player, pending)) {

            applyReward(player, pending);

        }

    }



    private PendingRedeem resolvePending(ItemStack item, Player player) {

        if (XPBottleUtil.isValidXPNote(item)) {

            int levels = XPBottleUtil.getXPAmount(item);

            if (levels <= 0 || levels > 10000) {

                player.sendMessage(ChatColor.RED + "Invalid XP Bottle.");

                return null;

            }

            return PendingRedeem.withdraw(levels);

        }



        if (!plugin.getConfig().getBoolean("exp-bottles.right-click-redeem", true)) {

            return null;

        }

        if (!XPBottleUtil.isPlainVanillaBottle(item)) {

            return null;

        }



        int count = Math.max(1, item.getAmount());

        return PendingRedeem.vanillaStack(count);

    }



    private void redeemFromHand(Player player, PendingRedeem pending) {

        if (!player.isOnline()) {

            return;

        }



        ItemStack hand = player.getItemInHand();

        if (!matchesPending(hand, pending)) {

            return;

        }



        pendingRedeem.remove(player.getUniqueId());

        if (!consumeForPending(player, pending)) {

            return;

        }

        applyReward(player, pending);

    }



    private boolean matchesPending(ItemStack hand, PendingRedeem pending) {

        if (pending.type == PendingType.WITHDRAW) {

            return XPBottleUtil.isValidXPNote(hand)

                    && XPBottleUtil.getXPAmount(hand) == pending.withdrawLevels;

        }

        return XPBottleUtil.isPlainVanillaBottle(hand) && hand.getAmount() >= pending.stackSize;

    }



    private boolean consumeForPending(Player player, PendingRedeem pending) {

        ItemStack hand = player.getItemInHand();

        if (!matchesPending(hand, pending)) {

            return false;

        }



        if (pending.type == PendingType.WITHDRAW) {

            consumeOne(player, hand);

            return true;

        }



        int remaining = hand.getAmount() - pending.stackSize;

        if (remaining > 0) {

            hand.setAmount(remaining);

        } else {

            player.setItemInHand(null);

        }

        player.updateInventory();

        return true;

    }



    private void applyReward(Player player, PendingRedeem pending) {

        if (pending.type == PendingType.WITHDRAW) {

            applyLevels(player, pending.withdrawLevels,

                    ChatColor.GREEN + "Redeemed "

                            + ChatColor.YELLOW + String.format("%,d", pending.withdrawLevels)

                            + ChatColor.GREEN + " XP levels!");

            return;

        }



        int min = plugin.getConfig().getInt("exp-bottles.xp-min-per-bottle", 3);

        int max = plugin.getConfig().getInt("exp-bottles.xp-max-per-bottle", 11);



        int beforeTotal = ExperienceManager.getTotalExperience(player);

        int beforeLevel = ExperienceManager.calculateLevelAndProgress(beforeTotal)[0];



        int rolledXp = 0;

        for (int i = 0; i < pending.stackSize; i++) {

            int amount = XPBottleUtil.rollSingleVanillaXp(min, max);

            if (amount <= 0) {

                continue;

            }

            rolledXp += amount;

            player.giveExp(amount);

        }



        int afterTotal = ExperienceManager.getTotalExperience(player);

        int afterLevel = ExperienceManager.calculateLevelAndProgress(afterTotal)[0];

        int levelsGained = Math.max(0, afterLevel - beforeLevel);



        StringBuilder message = new StringBuilder();

        message.append(ChatColor.GREEN).append("§l✓ ").append(ChatColor.GREEN).append("Redeemed ")

                .append(ChatColor.YELLOW).append(String.format("%,d", pending.stackSize))

                .append(ChatColor.GREEN).append(" experience bottle")

                .append(pending.stackSize == 1 ? "" : "s")

                .append(ChatColor.GREEN).append(" (")

                .append(ChatColor.YELLOW).append("+").append(String.format("%,d", rolledXp))

                .append(ChatColor.GREEN).append(" XP");

        if (levelsGained > 0) {

            message.append(ChatColor.GREEN).append(", ")

                    .append(ChatColor.YELLOW).append("+").append(levelsGained)

                    .append(ChatColor.GREEN).append(" level")

                    .append(levelsGained == 1 ? "" : "s");

        }

        message.append(ChatColor.GREEN).append(")!");



        player.sendMessage(message.toString());

        player.playSound(player.getLocation(), Sound.ORB_PICKUP, 0.7f, 1.4f);

    }



    private void applyLevels(Player player, int levels, String message) {

        int currentLevels = ExperienceManager.getAvailableLevels(player);

        player.setLevel(currentLevels + levels);

        player.sendMessage(ChatColor.GREEN + "§l✓ " + message);

        player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1.2f);

    }



    private void consumeOne(Player player, ItemStack item) {

        if (item.getAmount() > 1) {

            item.setAmount(item.getAmount() - 1);

        } else {

            player.setItemInHand(null);

        }

        player.updateInventory();

    }



    private enum PendingType {

        WITHDRAW,

        VANILLA_STACK

    }



    private static final class PendingRedeem {

        final PendingType type;

        final int withdrawLevels;

        final int stackSize;



        private PendingRedeem(PendingType type, int withdrawLevels, int stackSize) {

            this.type = type;

            this.withdrawLevels = withdrawLevels;

            this.stackSize = stackSize;

        }



        static PendingRedeem withdraw(int levels) {

            return new PendingRedeem(PendingType.WITHDRAW, levels, 1);

        }



        static PendingRedeem vanillaStack(int stackSize) {

            return new PendingRedeem(PendingType.VANILLA_STACK, 0, stackSize);

        }

    }

}


