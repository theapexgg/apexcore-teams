package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.VoteManager;
import gg.theapex.core.util.WeekendRewardBoost;
import gg.theapex.core.utils.ChatUtil;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class VoteGUI implements Listener {

    public static final String TITLE = ChatColor.DARK_GRAY + "Voting";
    private static final int[] LINK_SLOTS = {20, 21, 22, 23, 24};

    private final ApexCore plugin;

    public VoteGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player player) {
        Inventory inv = Bukkit.createInventory(new Holder(), 54, TITLE);
        fill(inv);

        VoteManager voteManager = plugin.getVoteManager();
        List<String> links = voteManager.getVoteLinks();

        inv.setItem(4, buildInfo(player));
        for (int i = 0; i < LINK_SLOTS.length; i++) {
            String url = i < links.size() ? links.get(i) : null;
            inv.setItem(LINK_SLOTS[i], buildVoteLink(i + 1, url));
        }
        inv.setItem(31, buildLeaderboard());

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.6f, 1.1f);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        if (event.getInventory() == null || !(event.getInventory().getHolder() instanceof Holder)) return;
        if (!TITLE.equals(event.getInventory().getTitle())) return;

        event.setCancelled(true);
        Player player = (Player) event.getWhoClicked();
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= event.getInventory().getSize()) return;

        List<String> links = plugin.getVoteManager().getVoteLinks();
        for (int i = 0; i < LINK_SLOTS.length; i++) {
            if (slot == LINK_SLOTS[i]) {
                if (i >= links.size()) {
                    player.sendMessage(ChatUtil.color("&cThat vote link is not configured."));
                    return;
                }
                player.closeInventory();
                sendClickableLink(player, i + 1, links.get(i));
                player.playSound(player.getLocation(), Sound.CLICK, 0.7f, 1.35f);
                return;
            }
        }
    }

    private ItemStack buildInfo(Player player) {
        VoteManager vm = plugin.getVoteManager();
        ItemStack item = new ItemStack(Material.EMERALD);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&6&lAPEX VOTING"));
        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&7Vote daily for rewards."));
        lore.add("");
        lore.add(ChatUtil.color("&fRewards per vote"));
        lore.add(ChatUtil.color(" &8- &e1x Vote Crate Key"));
        String bookTier = plugin.getConfig().getString("vote.rewards.mystery-book", "Common");
        if (bookTier != null && !bookTier.trim().isEmpty()) {
            lore.add(ChatUtil.color(" &8- &f" + bookTier.trim() + " Enchantment Book"));
        }
        int xpBottles = plugin.getConfig().getInt("vote.rewards.xp-bottles", 16);
        lore.add(ChatUtil.color(" &8- &b" + xpBottles + " XP bottles"));
        int voteTokens = plugin.getConfig().getInt("team-tokens.rewards.vote", 0);
        if (voteTokens > 0) {
            lore.add(ChatUtil.color(" &8- &b+" + voteTokens + " Team Tokens"));
        }
        lore.add(ChatUtil.color(" &8- &a$" + (int) plugin.getConfig().getDouble("vote.rewards.money", 400)));
        int mobMin = plugin.getConfig().getInt("vote.rewards.mobcoins-min", 50);
        int mobMax = Math.max(mobMin, plugin.getConfig().getInt("vote.rewards.mobcoins-max", 100));
        lore.add(ChatUtil.color(" &8- &6" + mobMin + (mobMax > mobMin ? "-" + mobMax : "") + " MobCoins &7· &bApex XP"));
        lore.add(ChatUtil.color(" &8- &d10% chance &7of an &eextra key"));
        if (WeekendRewardBoost.isVoteActive(plugin)) {
            lore.add("");
            lore.add(ChatUtil.color("&e&lWEEKEND &8» &aDouble vote rewards active!"));
        }
        if (vm.isWarriorGiftEnabled()
                && !vm.hasClaimedWarriorGift(player)
                && !VoteManager.alreadyHasWarriorOrHigher(player)) {
            int need = vm.getWarriorGiftVotesRequired();
            int have = Math.min(vm.getWarriorGiftProgress(player), need);
            lore.add("");
            lore.add(ChatUtil.color("&7Warrior tag (30d) in &d/gifts &7at &e" + need));
            lore.add(ChatUtil.color(" &8- &e" + have + "&7/&e" + need + " &7votes"));
        }
        lore.add("");
        lore.add(ChatUtil.color("&7Your votes: &e" + vm.getMonthlyVotes(player)));
        lore.add(ChatUtil.color("&7Vote party: &e" + vm.getPartyVotes() + "&7/&e" + vm.getPartyGoal()));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildVoteLink(int index, String url) {
        ItemStack item = new ItemStack(url == null ? Material.BARRIER : Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(url == null
                ? "&c&lVote #" + index + " Missing"
                : "&e&lVote Site #" + index));
        meta.setLore(Arrays.asList(
                ChatUtil.color(url == null ? "&cNot configured." : "&7Click to get the link.")
        ));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildLeaderboard() {
        VoteManager vm = plugin.getVoteManager();
        ItemStack item = new ItemStack(Material.GOLD_BLOCK);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&6&lMonthly Vote Rewards"));

        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&7Top 3 voters win &a$10 Store Credit&7."));
        lore.add("");
        lore.add(ChatUtil.color("&7Month: &f" + vm.getCurrentVoteMonth()));

        List<VoteManager.MonthlyVoteEntry> top = vm.getTopMonthlyVotes(10);
        if (top.isEmpty()) {
            lore.add(ChatUtil.color(" &8- &7No votes yet."));
        } else {
            for (int i = 0; i < top.size(); i++) {
                VoteManager.MonthlyVoteEntry entry = top.get(i);
                String color = i == 0 ? "&a" : i < 3 ? "&e" : "&7";
                lore.add(ChatUtil.color(" " + color + "#" + (i + 1) + " &f" + entry.getName()
                        + " &8- " + color + entry.getVotes()));
            }
        }
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private void sendClickableLink(Player player, int index, String url) {
        TextComponent msg = new TextComponent(ChatUtil.color("&6&lVOTE &8» &eVote Site #" + index
                + " &7(click to open)"));
        msg.setClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, url));
        msg.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                TextComponent.fromLegacyText(ChatUtil.color("&aOpen vote link\n&7" + url))));
        player.spigot().sendMessage(new BaseComponent[]{msg});
    }

    private void fill(Inventory inv) {
        ItemStack border = pane((short) 7);
        ItemStack accent = pane((short) 4);
        ItemStack dark = pane((short) 15);

        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, dark);
        for (int i = 0; i < 9; i++) inv.setItem(i, (i == 0 || i == 8) ? accent : border);
        for (int i = 45; i < 54; i++) inv.setItem(i, (i == 45 || i == 53) ? accent : border);
        for (int row = 1; row <= 4; row++) {
            inv.setItem(row * 9, border);
            inv.setItem(row * 9 + 8, border);
        }
    }

    private ItemStack pane(short data) {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(" ");
        item.setItemMeta(meta);
        return item;
    }

    public static final class Holder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }
}
