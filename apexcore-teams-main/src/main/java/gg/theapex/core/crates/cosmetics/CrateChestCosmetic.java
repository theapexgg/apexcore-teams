package gg.theapex.core.crates.cosmetics;

import gg.theapex.core.ApexCore;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.crates.CrateReward;
import gg.theapex.core.gui.CrateOpenGUI;
import gg.theapex.core.gui.CratePreviewGUI;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class CrateChestCosmetic {

    public static void open(Player player, Crate crate, ItemStack key) {
        // FIX: capture real slot before animation
        final int keySlot = player.getInventory().getHeldItemSlot();

        Random random = new Random();
        final CrateReward winningReward = getRandomReward(crate, random);

        // FIX: Use shared title constant so isCrateTitle() matches
        String title = CrateOpenGUI.TITLE_PREFIX + crate.getDisplayName();
        Inventory inv = Bukkit.createInventory(null, 27, title);

        ItemStack bg = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) crate.getGlassColor());
        ItemMeta bgm = bg.getItemMeta();
        bgm.setDisplayName(" ");
        bg.setItemMeta(bgm);
        for (int i = 0; i < 27; i++) {
            if (i < 9 || i > 17) inv.setItem(i, bg);
        }

        ItemStack indicatorTop = new ItemStack(Material.REDSTONE_TORCH_ON);
        ItemMeta imTop = indicatorTop.getItemMeta();
        imTop.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&c&l↓ WINNER ↓"));
        indicatorTop.setItemMeta(imTop);
        inv.setItem(4, indicatorTop);

        ItemStack indicatorBottom = new ItemStack(Material.REDSTONE_TORCH_ON);
        ItemMeta imBottom = indicatorBottom.getItemMeta();
        imBottom.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&c&l↑ WINNER ↑"));
        indicatorBottom.setItemMeta(imBottom);
        inv.setItem(22, indicatorBottom);

        player.openInventory(inv);

        List<CrateReward> spinSequence = new ArrayList<>();
        for (int i = 0; i < 50; i++) spinSequence.add(getRandomReward(crate, random));
        spinSequence.set(40, winningReward);

        new BukkitRunnable() {
            int currentIndex = 0;
            int timer = 0;
            int delay = 1;
            boolean finished = false; // FIX: internal guard against double-finish

            @Override
            public void run() {
                // FIX: if inventory was closed externally, stop task cleanly
                if (!player.isOnline()) {
                    if (!finished) {
                        finished = true;
                        this.cancel();
                        doFinish();
                    }
                    return;
                }

                // FIX: Check title to detect external close without double-rewarding
                if (player.getOpenInventory() == null
                        || !player.getOpenInventory().getTitle().equals(title)) {
                    if (!finished) {
                        finished = true;
                        this.cancel();
                        doFinish();
                    }
                    return;
                }

                if (timer < delay) { timer++; return; }
                timer = 0;

                if (currentIndex >= 15) delay = 2;
                if (currentIndex >= 25) delay = 3;
                if (currentIndex >= 31) delay = 5;
                if (currentIndex >= 34) delay = 8;

                if (currentIndex >= 36) {
                    if (!finished) {
                        finished = true;
                        this.cancel();
                        player.playSound(player.getLocation(), Sound.LEVEL_UP, 1.0f, 1.0f);
                        doFinish();
                    }
                    return;
                }

                for (int i = 0; i < 9; i++) {
                    CrateReward r = spinSequence.get(currentIndex + i);
                    inv.setItem(9 + i, createDisplayItem(r));
                }
                player.playSound(player.getLocation(), Sound.CLICK, 1.0f, 1.0f);
                currentIndex++;
            }

            private void doFinish() {
                CrateOpenGUI.giveReward(player, winningReward, crate);
                CrateOpenGUI.recordOpen(player, crate, winningReward);
                ApexCore.getInstance().getCrateManager().awardCrateOpenXp(player);
                ApexCore.getInstance().getCrateManager().removeOpener(player); // FIX: was missing
            }
        }.runTaskTimer(ApexCore.getInstance(), 0L, 1L);
    }

    private static ItemStack createDisplayItem(CrateReward reward) {
        return CratePreviewGUI.createSmartRewardDisplay(reward);
    }

    private static CrateReward getRandomReward(Crate crate, Random random) {
        double totalWeight = crate.getTotalChance();
        double rand = random.nextDouble() * totalWeight;
        double currentWeight = 0.0;
        for (CrateReward reward : crate.getRewards()) {
            currentWeight += reward.getChance();
            if (rand < currentWeight) return reward;
        }
        return crate.getRewards().get(crate.getRewards().size() - 1);
    }
}
