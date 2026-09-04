package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.ClanWarManager;
import gg.theapex.core.managers.ClanWarManager.CWState;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

/**
 * Admin control panel for the Team War Series.
 *
 * Rows:
 *  0 — Border + title header
 *  1 — Season info tile  |  State tile  |  Prize tile  |  Round tile
 *  2 — Bracket tiles (up to 7 pending matches)
 *  3 — Registered clans overview
 *  4 — Staff action buttons: [Pause/Resume] [Advance Round] [Forfeit Clan] [Set Prize] [End Season] [Seed]
 *  5 — Bottom border
 */
public class ClanWarAdminGUI implements InventoryHolder, Listener {

    public static final String TITLE = ChatColor.DARK_RED + "" + ChatColor.BOLD + "Staff" + ChatColor.DARK_GRAY + " ✦ " + ChatColor.GOLD + "Team War Panel";

    // Action slots
    private static final int SLOT_PAUSE   = 45;
    private static final int SLOT_ADVANCE = 46;
    private static final int SLOT_FORFEIT = 47;
    private static final int SLOT_KIT     = 48;
    private static final int SLOT_SETPRIZE= 49;
    private static final int SLOT_SEED    = 51;
    private static final int SLOT_END     = 52;

    private static final int[] BRACKET_SLOTS = {19, 20, 21, 22, 23, 24, 25};

    private final ApexCore plugin;
    private Inventory inventory;
    private boolean eventsRegistered = false;

    // Chat listeners for input
    private final Set<UUID> awaitingForfeit  = new HashSet<>();
    private final Set<UUID> awaitingSetPrize = new HashSet<>();

    public ClanWarAdminGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    // ── Open / Render ─────────────────────────────────────────────────────────

    public void open(Player player) {
        render(player);
        // Guarded: open() is called on every reopen (render refresh, post-action),
        // so without this flag we'd register the same listener object N times.
        if (!eventsRegistered) {
            Bukkit.getPluginManager().registerEvents(this, plugin);
            eventsRegistered = true;
        }
    }

    private void render(Player player) {
        this.inventory = Bukkit.createInventory(this, 54, TITLE);
        ClanWarManager cwm = plugin.getClanWarManager();

        // ── Border ────────────────────────────────────────────────────────────
        fillBorder();

        // ── Row 0: Header ─────────────────────────────────────────────────────
        inventory.setItem(4, makeItem(Material.NETHER_STAR,
                ChatColor.GOLD + "" + ChatColor.BOLD + "APEX Team War Series",
                ChatColor.GRAY + "Staff control panel.",
                ChatColor.GRAY + "Season: " + ChatColor.WHITE + cwm.getSeasonName(),
                ChatColor.GRAY + "Prize:  " + ChatColor.YELLOW + cwm.getPrizeInfo()));

        // ── Row 1: Info tiles ─────────────────────────────────────────────────
        // State tile
        CWState state = cwm.getState();
        Material stateMat = state == CWState.RUNNING ? Material.EMERALD
                : state == CWState.PAUSED ? Material.GOLD_INGOT
                : state == CWState.REGISTRATION ? Material.PAPER
                : state == CWState.ENDED ? Material.BARRIER
                : Material.REDSTONE;
        inventory.setItem(10, makeItem(stateMat,
                ChatColor.GOLD + "State: " + ChatColor.WHITE + state.name(),
                ChatColor.GRAY + "Format: §f" + cwm.getTeamSize() + "v" + cwm.getTeamSize(),
                ChatColor.GRAY + "Round:  §f" + cwm.getCurrentRound()));

        // Registered clans count tile
        inventory.setItem(12, makeItem(Material.BOOK,
                ChatColor.AQUA + "Registered Teams: " + ChatColor.WHITE + cwm.getRegisteredClans().size(),
                buildClanList(cwm)));

        // Bracket pending tile
        inventory.setItem(14, makeItem(Material.MAP,
                ChatColor.YELLOW + "Pending Matches: " + ChatColor.WHITE + cwm.getBracket().size(),
                buildBracketLines(cwm)));

        // Season points top-3 tile
        inventory.setItem(16, makeItem(Material.DIAMOND,
                ChatColor.GOLD + "Season Standings",
                buildStandingsLines(cwm)));

        // ── Row 2: Bracket matches ────────────────────────────────────────────
        List<String[]> bracket = cwm.getBracket();
        for (int i = 0; i < BRACKET_SLOTS.length; i++) {
            if (i < bracket.size()) {
                String[] m = bracket.get(i);
                inventory.setItem(BRACKET_SLOTS[i], makeItem(Material.DIAMOND_SWORD,
                        ChatColor.GOLD + "Match " + (i + 1),
                        ChatColor.RED + "⚔ " + m[0].toUpperCase(),
                        ChatColor.GRAY + "   vs",
                        ChatColor.AQUA + "⚔ " + m[1].toUpperCase(),
                        "",
                        ChatColor.GREEN + "Click to START fight",
                        ChatColor.DARK_GRAY + "Override: /cw win <w> <l>"));
                ItemStack it = inventory.getItem(BRACKET_SLOTS[i]);
                it.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.DAMAGE_ALL, 1);
                ItemMeta m2 = it.getItemMeta();
                m2.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ENCHANTS);
                it.setItemMeta(m2);
            } else {
                inventory.setItem(BRACKET_SLOTS[i], glassPane(8));
            }
        }

        // ── Row 3: Clan roster overview ───────────────────────────────────────
        int[] clanSlots = {28, 29, 30, 31, 32, 33, 34};
        int ci = 0;
        for (Map.Entry<String, List<UUID>> entry : cwm.getRegisteredClans().entrySet()) {
            if (ci >= clanSlots.length) break;
            int wins = cwm.getBracketWins().getOrDefault(entry.getKey(), 0);
            inventory.setItem(clanSlots[ci], makeItem(Material.SKULL_ITEM,
                    ChatColor.YELLOW + "" + ChatColor.BOLD + entry.getKey().toUpperCase(),
                    ChatColor.GRAY + "Roster size: §f" + entry.getValue().size(),
                    ChatColor.GRAY + "Season wins: §f" + wins,
                    ChatColor.GRAY + "Points: §e" + plugin.getClanWarManager().getSeasonPoints()
                            .getOrDefault(entry.getKey(), 0),
                    "",
                    ChatColor.RED + "Shift+Left → Forfeit"));
            ci++;
        }
        for (int i = ci; i < clanSlots.length; i++) inventory.setItem(clanSlots[i], glassPane(8));

        // ── Row 4: Action buttons ─────────────────────────────────────────────

        // Pause / Resume toggle
        boolean paused = state == CWState.PAUSED;
        inventory.setItem(SLOT_PAUSE, makeItem(
                paused ? Material.EMERALD : Material.GOLD_INGOT,
                paused ? ChatColor.GREEN + "▶ RESUME War" : ChatColor.YELLOW + "⏸ PAUSE War",
                paused ? ChatColor.GRAY + "Resume the Team War Series." : ChatColor.GRAY + "Pause — no results can be reported."));

        // Advance round
        inventory.setItem(SLOT_ADVANCE, makeItem(Material.ARROW,
                ChatColor.AQUA + "⟩ Advance to Next Round",
                ChatColor.GRAY + "Move to Round " + (cwm.getCurrentRound() + 1) + ".",
                ChatColor.GRAY + "Only works if current round matches are complete."));

        // Forfeit clan input
        inventory.setItem(SLOT_FORFEIT, makeItem(Material.REDSTONE,
                ChatColor.RED + "✖ Forfeit a Team",
                ChatColor.GRAY + "Click, then type the team tag in chat.",
                ChatColor.GRAY + "Their bracket opponent gets a BYE."));

        // Season kit cycle
        inventory.setItem(SLOT_KIT, makeItem(Material.DIAMOND_CHESTPLATE,
                ChatColor.AQUA + "Fight Kit",
                ChatColor.GRAY + "Current: " + ChatColor.WHITE + cwm.kitDisplayName(),
                ChatColor.GRAY + "Click to cycle Own Items / presets.",
                ChatColor.DARK_GRAY + "Or /cw kit <id>"));

        // Set prize
        inventory.setItem(SLOT_SETPRIZE, makeItem(Material.GOLD_NUGGET,
                ChatColor.GOLD + "✎ Set Prize",
                ChatColor.GRAY + "Current: " + ChatColor.WHITE + cwm.getPrizeInfo(),
                ChatColor.GRAY + "Click to type new prize text."));

        // Seed bracket
        inventory.setItem(SLOT_SEED, makeItem(Material.BOOK,
                ChatColor.YELLOW + "⚡ Generate Bracket",
                ChatColor.GRAY + "Seeds a bracket from registered teams.",
                ChatColor.GRAY + "Registration must be open."));

        // End season
        inventory.setItem(SLOT_END, makeItem(Material.BARRIER,
                ChatColor.DARK_RED + "⚑ End Season",
                ChatColor.GRAY + "Ends the season and announces standings.",
                ChatColor.RED + "Caution: this is final."));

        if (player.getOpenInventory() != null
                && player.getOpenInventory().getTopInventory().getHolder() == this) {
            player.getOpenInventory().getTopInventory().setContents(inventory.getContents());
        } else {
            player.openInventory(inventory);
            player.playSound(player.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
        }
    }

    // ── Click handler ─────────────────────────────────────────────────────────

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        if (e.getInventory().getHolder() != this) return;
        e.setCancelled(true);

        Player p = (Player) e.getWhoClicked();
        int slot = e.getRawSlot();
        ClanWarManager cwm = plugin.getClanWarManager();

        if (slot < 0 || slot >= 54) return;

        // Start pending bracket match
        for (int i = 0; i < BRACKET_SLOTS.length; i++) {
            if (slot == BRACKET_SLOTS[i]) {
                List<String[]> bracket = cwm.getBracket();
                if (i >= bracket.size()) return;
                String[] m = bracket.get(i);
                p.closeInventory();
                cwm.getFights().startMatch(p, m[0], m[1]);
                scheduleReopen(p);
                return;
            }
        }

        // Clan forfeit from clan-row via shift+left
        int[] clanSlots = {28, 29, 30, 31, 32, 33, 34};
        for (int cs : clanSlots) {
            if (slot == cs && e.getClick() == org.bukkit.event.inventory.ClickType.SHIFT_LEFT) {
                ItemStack item = inventory.getItem(slot);
                if (item == null || item.getType() == Material.STAINED_GLASS_PANE) return;
                String tag = ChatColor.stripColor(item.getItemMeta().getDisplayName()).toLowerCase().trim();
                p.closeInventory();
                cwm.forfeitClan(tag, p);
                p.sendMessage(ChatColor.GOLD + "✦ " + ChatColor.GRAY + "Forfeited: " + ChatColor.YELLOW + tag.toUpperCase());
                scheduleReopen(p);
                return;
            }
        }

        switch (slot) {
            case SLOT_PAUSE: {
                if (cwm.getState() == CWState.PAUSED) cwm.resume(p);
                else cwm.pause(p);
                render(p);
                p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 1.3f);
                break;
            }
            case SLOT_ADVANCE: {
                cwm.advanceRound(p);
                render(p);
                p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);
                break;
            }
            case SLOT_FORFEIT: {
                p.closeInventory();
                awaitingForfeit.add(p.getUniqueId());
                p.sendMessage(ChatColor.GOLD + "✦ " + ChatColor.GRAY + "Type the §eteam tag §7to forfeit (or §ccancel§7):");
                break;
            }
            case SLOT_KIT: {
                cwm.cycleKit(p);
                render(p);
                p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 1.5f);
                break;
            }
            case SLOT_SETPRIZE: {
                p.closeInventory();
                awaitingSetPrize.add(p.getUniqueId());
                p.sendMessage(ChatColor.GOLD + "✦ " + ChatColor.GRAY + "Type the new §eprize text §7(or §ccancel§7):");
                p.sendMessage(ChatColor.GRAY + "Current: §f" + cwm.getPrizeInfo());
                break;
            }
            case SLOT_SEED: {
                cwm.seedBracket(p);
                render(p);
                break;
            }
            case SLOT_END: {
                p.closeInventory();
                // End without an explicit champion — checkBracketProgress will handle it
                cwm.endSeason(null, p);
                p.sendMessage(ChatColor.GOLD + "✦ " + ChatColor.GRAY + "Season ended.");
                break;
            }
            default:
                break;
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        // Keep listener alive only if we're waiting for chat input
        if (e.getInventory().getHolder() == this) {
            UUID uid = e.getPlayer().getUniqueId();
            if (!awaitingForfeit.contains(uid) && !awaitingSetPrize.contains(uid)) {
                HandlerList.unregisterAll(this);
            }
        }
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent e) {
        UUID uid = e.getPlayer().getUniqueId();
        Player p = e.getPlayer();
        ClanWarManager cwm = plugin.getClanWarManager();

        if (awaitingForfeit.contains(uid)) {
            e.setCancelled(true);
            awaitingForfeit.remove(uid);
            String input = e.getMessage().trim();
            if (!input.equalsIgnoreCase("cancel")) {
                Bukkit.getScheduler().runTask(plugin, () -> cwm.forfeitClan(input, p));
            } else {
                p.sendMessage(ChatColor.GRAY + "Forfeit cancelled.");
            }
            scheduleReopen(p);
        } else if (awaitingSetPrize.contains(uid)) {
            e.setCancelled(true);
            awaitingSetPrize.remove(uid);
            String input = e.getMessage().trim();
            if (!input.equalsIgnoreCase("cancel")) {
                cwm.setPrizeInfo(input);
                p.sendMessage(ChatColor.GREEN + "✔ Prize updated: " + ChatColor.WHITE + input);
            } else {
                p.sendMessage(ChatColor.GRAY + "Prize update cancelled.");
            }
            scheduleReopen(p);
        }
    }

    private void scheduleReopen(Player p) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) render(p);
            else HandlerList.unregisterAll(this);
        }, 2L);
    }

    @Override
    public Inventory getInventory() { return inventory; }

    // ── Build info strings ─────────────────────────────────────────────────────

    private String[] buildClanList(ClanWarManager cwm) {
        List<String> lines = new ArrayList<>();
        cwm.getRegisteredClans().keySet().forEach(t -> lines.add(ChatColor.GRAY + "§8» §e" + t.toUpperCase()));
        if (lines.isEmpty()) lines.add(ChatColor.GRAY + "None yet.");
        return lines.toArray(new String[0]);
    }

    private String[] buildBracketLines(ClanWarManager cwm) {
        List<String> lines = new ArrayList<>();
        List<String[]> bracket = cwm.getBracket();
        if (bracket.isEmpty()) { lines.add(ChatColor.GRAY + "No matches pending."); }
        else for (String[] m : bracket)
            lines.add(ChatColor.GRAY + "§e" + m[0].toUpperCase() + " §7vs §6" + m[1].toUpperCase());
        return lines.toArray(new String[0]);
    }

    private String[] buildStandingsLines(ClanWarManager cwm) {
        List<String> lines = new ArrayList<>();
        cwm.getSeasonPoints().entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .limit(5)
                .forEach(e -> lines.add(ChatColor.GRAY + "§e" + e.getKey().toUpperCase() + " §8— §f" + e.getValue() + " pts"));
        if (lines.isEmpty()) lines.add(ChatColor.GRAY + "No data yet.");
        return lines.toArray(new String[0]);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private ItemStack makeItem(Material mat, String name, String... lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        List<String> l = new ArrayList<>();
        for (String s : lore) l.add(s.startsWith("§") ? s : ChatColor.GRAY + s);
        meta.setLore(l);
        item.setItemMeta(meta);
        return item;
    }

    private void fillBorder() {
        ItemStack b = glassPane(7);
        for (int i = 0; i < 9; i++) inventory.setItem(i, b);
        for (int i = 45; i < 54; i++) inventory.setItem(i, b); // overwritten by toolbar
        for (int i = 9; i < 45; i += 9) { inventory.setItem(i, b); inventory.setItem(i + 8, b); }
    }

    private ItemStack glassPane(int data) {
        ItemStack g = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) data);
        ItemMeta m = g.getItemMeta(); m.setDisplayName(" "); g.setItemMeta(m);
        return g;
    }
}
