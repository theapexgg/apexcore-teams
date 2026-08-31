package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.managers.TeamBundleManager;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.GuiTitles;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Admin console for Team Bundles: list, give to vault, edit rewards, reset claims.
 */
public final class TeamBundlesAdminGUI implements Listener {

    private final ApexCore plugin;
    private final Map<UUID, AdminSession> sessions = new HashMap<UUID, AdminSession>();
    private final Map<UUID, Boolean> openedFromHub = new HashMap<UUID, Boolean>();

    public TeamBundlesAdminGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public static final class MainHolder implements InventoryHolder {
        private final Map<Integer, String> slotToBundle = new HashMap<Integer, String>();

        public void map(int slot, String bundleId) {
            slotToBundle.put(slot, bundleId);
        }

        public String get(int slot) {
            return slotToBundle.get(slot);
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public static final class EditorHolder implements InventoryHolder {
        private final String bundleId;

        public EditorHolder(String bundleId) {
            this.bundleId = bundleId;
        }

        public String getBundleId() {
            return bundleId;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    private enum Awaiting {
        GIVE_TEAM, RESET_TEAM, CREATE_ID, SET_DISPLAY, ADD_REWARD, ADD_LORE
    }

    private static final class AdminSession {
        String focusBundleId;
        Awaiting awaiting;
    }

    public void openMain(Player player) {
        openMain(player, Boolean.TRUE.equals(openedFromHub.get(player.getUniqueId())));
    }

    public void openMain(Player player, boolean fromHub) {
        TeamBundleManager manager = plugin.getTeamBundleManager();
        if (manager == null) {
            player.sendMessage(ApexTheme.prefix("&cTeam Bundle manager is not loaded."));
            return;
        }

        if (fromHub) {
            openedFromHub.put(player.getUniqueId(), Boolean.TRUE);
        } else {
            openedFromHub.remove(player.getUniqueId());
        }

        MainHolder holder = new MainHolder();
        Inventory inv = Bukkit.createInventory(holder, 54, GuiTitles.action("TEAM BUNDLES"));

        int slot = 0;
        for (TeamBundleManager.BundleDefinition def : manager.getBundles().values()) {
            if (slot >= 45) {
                break;
            }
            holder.map(slot, def.getId());
            inv.setItem(slot, buildBundleIcon(manager, def));
            slot++;
        }

        if (fromHub) {
            inv.setItem(45, named(Material.ARROW, "&c« Back",
                    "&7Return to Team Admin hub."));
            inv.setItem(46, named(Material.EMERALD, "&a&lCreate Bundle",
                    "&7Chat prompt for a new bundle id.",
                    "&8a-z 0-9 _ only"));
        } else {
            inv.setItem(45, named(Material.EMERALD, "&a&lCreate Bundle",
                    "&7Chat prompt for a new bundle id.",
                    "&8a-z 0-9 _ only"));
        }
        inv.setItem(49, named(Material.BOOK, "&e&lHelp",
                "&eLeft-click &7bundle → open editor",
                "&eShift-left &7→ give to team (chat name)",
                "&eShift-right &7→ get item",
                "&eQ &7→ delete bundle",
                "",
                "&7Also: &f/team admin bundles give <team> <id>"));
        inv.setItem(53, named(Material.REDSTONE, "&c&lReload Config",
                "&7Reload team-bundles from config.yml"));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CLICK, 1f, 1.2f);
    }

    public void openEditor(Player player, String bundleId) {
        TeamBundleManager manager = plugin.getTeamBundleManager();
        if (manager == null) {
            return;
        }
        TeamBundleManager.BundleDefinition def = manager.getBundle(bundleId);
        if (def == null) {
            player.sendMessage(ApexTheme.prefix("&cUnknown bundle."));
            openMain(player);
            return;
        }

        AdminSession session = session(player);
        session.focusBundleId = def.getId();

        EditorHolder holder = new EditorHolder(def.getId());
        Inventory inv = Bukkit.createInventory(holder, 54, GuiTitles.action("BUNDLE", def.getId()));

        inv.setItem(4, buildBundleIcon(manager, def));

        inv.setItem(19, named(Material.NAME_TAG, "&eSet Display Name",
                "&7Current: &r" + def.getDisplayName(),
                "&eClick &7→ chat prompt"));
        inv.setItem(21, named(Material.PAPER, "&eAdd Lore Line",
                "&7Append a lore line via chat.",
                "&eShift-click &7→ clear lore"));
        inv.setItem(23, named(Material.CHEST, "&aGive to Team Vault",
                "&7Type a team name in chat."));
        inv.setItem(25, named(Material.ENDER_CHEST, "&dGet Item",
                "&7Puts a bundle item in your inventory."));

        inv.setItem(28, named(Material.GOLD_INGOT, "&6Add Reward",
                "&7Formats:",
                "&fmoney_pouch <tier> [qty]",
                "&fkey <crate> [qty]",
                "&fitem <giveitem id> [qty]",
                "&fcommand <console cmd>",
                "&fbroadcast <msg>",
                "&fmessage <team msg>",
                "",
                "&7Placeholders: &f%leader% %player% %team%"));
        inv.setItem(30, named(Material.BARRIER, "&cClear Rewards",
                "&7Removes all reward lines."));
        inv.setItem(32, named(Material.WATCH, "&eReset Team Claim",
                "&7Type a team name to clear their",
                "&7claimed flag for this bundle."));
        inv.setItem(34, named(Material.BOOK_AND_QUILL, "&aSave to Config",
                "&7Writes this bundle to config.yml"));

        int rewardSlot = 36;
        for (int i = 0; i < def.getRewards().size() && rewardSlot < 54; i++) {
            String reward = def.getRewards().get(i);
            inv.setItem(rewardSlot, named(Material.STORAGE_MINECART, "&fReward #" + (i + 1),
                    "&7" + reward,
                    "",
                    "&cRight-click &7to remove"));
            rewardSlot++;
        }

        inv.setItem(45, named(Material.ARROW, "&7Back"));

        player.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) {
            return;
        }
        if (!(event.getInventory().getHolder() instanceof MainHolder)
                && !(event.getInventory().getHolder() instanceof EditorHolder)) {
            return;
        }
        event.setCancelled(true);
        if (event.getRawSlot() < 0 || event.getRawSlot() >= event.getInventory().getSize()) {
            return;
        }

        Player player = (Player) event.getWhoClicked();
        if (!player.hasPermission("apex.admin")) {
            player.closeInventory();
            return;
        }

        TeamBundleManager manager = plugin.getTeamBundleManager();
        if (manager == null) {
            return;
        }

        if (event.getInventory().getHolder() instanceof MainHolder) {
            handleMainClick(player, (MainHolder) event.getInventory().getHolder(), event, manager);
            return;
        }
        handleEditorClick(player, (EditorHolder) event.getInventory().getHolder(), event, manager);
    }

    private void handleMainClick(Player player, MainHolder holder, InventoryClickEvent event,
                                 TeamBundleManager manager) {
        int slot = event.getRawSlot();
        boolean fromHub = Boolean.TRUE.equals(openedFromHub.get(player.getUniqueId()));
        if (slot == 45) {
            if (fromHub) {
                openedFromHub.remove(player.getUniqueId());
                if (plugin.getTeamAdminHubGUI() != null) {
                    plugin.getTeamAdminHubGUI().openHub(player);
                } else {
                    player.closeInventory();
                }
                return;
            }
            beginAwait(player, null, Awaiting.CREATE_ID);
            player.closeInventory();
            player.sendMessage(ApexTheme.prefix("&eType a new bundle id (&fa-z0-9_&e), or &ccancel&e."));
            return;
        }
        if (slot == 46 && fromHub) {
            beginAwait(player, null, Awaiting.CREATE_ID);
            player.closeInventory();
            player.sendMessage(ApexTheme.prefix("&eType a new bundle id (&fa-z0-9_&e), or &ccancel&e."));
            return;
        }
        if (slot == 53) {
            manager.reload();
            player.sendMessage(ApexTheme.prefix("&aReloaded team-bundles."));
            openMain(player, fromHub);
            return;
        }
        if (slot == 49) {
            return;
        }

        String bundleId = holder.get(slot);
        if (bundleId == null) {
            return;
        }

        if (event.getClick() == ClickType.DROP || event.getClick() == ClickType.CONTROL_DROP) {
            if (manager.deleteBundle(bundleId)) {
                player.sendMessage(ApexTheme.prefix("&cDeleted bundle &f" + bundleId + "&c."));
            }
            openMain(player, fromHub);
            return;
        }
        if (event.isShiftClick() && event.isLeftClick()) {
            beginAwait(player, bundleId, Awaiting.GIVE_TEAM);
            player.closeInventory();
            player.sendMessage(ApexTheme.prefix("&eType the &fteam name &eto give &f"
                    + bundleId + "&e, or &ccancel&e."));
            return;
        }
        if (event.isShiftClick() && event.isRightClick()) {
            giveItem(player, manager, bundleId);
            return;
        }
        openEditor(player, bundleId);
    }

    private void handleEditorClick(Player player, EditorHolder holder, InventoryClickEvent event,
                                   TeamBundleManager manager) {
        String bundleId = holder.getBundleId();
        TeamBundleManager.BundleDefinition def = manager.getBundle(bundleId);
        if (def == null) {
            openMain(player);
            return;
        }

        int slot = event.getRawSlot();
        if (slot == 45) {
            openMain(player);
            return;
        }
        if (slot == 19) {
            beginAwait(player, bundleId, Awaiting.SET_DISPLAY);
            player.closeInventory();
            player.sendMessage(ApexTheme.prefix("&eType the new display name (& codes ok), or &ccancel&e."));
            return;
        }
        if (slot == 21) {
            if (event.isShiftClick()) {
                def.setLore(new ArrayList<String>());
                manager.saveBundleToConfig(def);
                player.sendMessage(ApexTheme.prefix("&aCleared lore."));
                openEditor(player, bundleId);
                return;
            }
            beginAwait(player, bundleId, Awaiting.ADD_LORE);
            player.closeInventory();
            player.sendMessage(ApexTheme.prefix("&eType a lore line to append, or &ccancel&e."));
            return;
        }
        if (slot == 23) {
            beginAwait(player, bundleId, Awaiting.GIVE_TEAM);
            player.closeInventory();
            player.sendMessage(ApexTheme.prefix("&eType the &fteam name &eto give &f"
                    + bundleId + "&e, or &ccancel&e."));
            return;
        }
        if (slot == 25) {
            giveItem(player, manager, bundleId);
            return;
        }
        if (slot == 28) {
            beginAwait(player, bundleId, Awaiting.ADD_REWARD);
            player.closeInventory();
            player.sendMessage(ApexTheme.prefix("&eType a reward line, or &ccancel&e."));
            player.sendMessage(ChatColor.GRAY + "Examples: money_pouch medium 1 | key spring 2 | item redeemvanguard 1 | command lp user %leader% ...");
            return;
        }
        if (slot == 30) {
            def.setRewards(new ArrayList<String>());
            manager.saveBundleToConfig(def);
            player.sendMessage(ApexTheme.prefix("&aCleared rewards."));
            openEditor(player, bundleId);
            return;
        }
        if (slot == 32) {
            beginAwait(player, bundleId, Awaiting.RESET_TEAM);
            player.closeInventory();
            player.sendMessage(ApexTheme.prefix("&eType the &fteam name &eto reset claim for &f"
                    + bundleId + "&e, or &ccancel&e."));
            return;
        }
        if (slot == 34) {
            manager.saveBundleToConfig(def);
            player.sendMessage(ApexTheme.prefix("&aSaved &f" + bundleId + " &ato config.yml."));
            openEditor(player, bundleId);
            return;
        }

        if (slot >= 36 && slot < 54 && event.isRightClick()) {
            int index = slot - 36;
            if (index >= 0 && index < def.getRewards().size()) {
                def.getRewards().remove(index);
                manager.saveBundleToConfig(def);
                player.sendMessage(ApexTheme.prefix("&cRemoved reward #" + (index + 1) + "."));
                openEditor(player, bundleId);
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof MainHolder
                || event.getInventory().getHolder() instanceof EditorHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        sessions.remove(id);
        openedFromHub.remove(id);
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        AdminSession session = sessions.get(player.getUniqueId());
        if (session == null || session.awaiting == null) {
            return;
        }
        event.setCancelled(true);
        final String message = event.getMessage().trim();
        final Awaiting awaiting = session.awaiting;
        final String bundleId = session.focusBundleId;
        session.awaiting = null;

        Bukkit.getScheduler().runTask(plugin, new Runnable() {
            @Override
            public void run() {
                if (message.equalsIgnoreCase("cancel")) {
                    player.sendMessage(ApexTheme.prefix("&7Cancelled."));
                    if (bundleId != null) {
                        openEditor(player, bundleId);
                    } else {
                        openMain(player);
                    }
                    return;
                }

                TeamBundleManager manager = plugin.getTeamBundleManager();
                if (manager == null) {
                    return;
                }

                switch (awaiting) {
                    case CREATE_ID: {
                        String id = message.toLowerCase(Locale.ROOT);
                        if (!id.matches("[a-z0-9_]+")) {
                            player.sendMessage(ApexTheme.prefix("&cInvalid id. Use a-z, 0-9, underscore."));
                            return;
                        }
                        if (manager.getBundle(id) != null) {
                            player.sendMessage(ApexTheme.prefix("&cThat bundle already exists."));
                            return;
                        }
                        List<String> lore = new ArrayList<String>();
                        lore.add("&7Click in the &fteam vault &7to claim.");
                        lore.add("&7Requires &e75%&7 of roster online.");
                        TeamBundleManager.BundleDefinition def = new TeamBundleManager.BundleDefinition(
                                id, "&d&l" + id + " Team Bundle", lore, new ArrayList<String>());
                        manager.saveBundleToConfig(def);
                        player.sendMessage(ApexTheme.prefix("&aCreated bundle &f" + id + "&a."));
                        openEditor(player, id);
                        break;
                    }
                    case SET_DISPLAY: {
                        TeamBundleManager.BundleDefinition def = manager.getBundle(bundleId);
                        if (def == null) {
                            openMain(player);
                            return;
                        }
                        def.setDisplayName(message);
                        manager.saveBundleToConfig(def);
                        player.sendMessage(ApexTheme.prefix("&aUpdated display name."));
                        openEditor(player, bundleId);
                        break;
                    }
                    case ADD_LORE: {
                        TeamBundleManager.BundleDefinition def = manager.getBundle(bundleId);
                        if (def == null) {
                            openMain(player);
                            return;
                        }
                        def.getLore().add(message);
                        manager.saveBundleToConfig(def);
                        player.sendMessage(ApexTheme.prefix("&aAdded lore line."));
                        openEditor(player, bundleId);
                        break;
                    }
                    case ADD_REWARD: {
                        TeamBundleManager.BundleDefinition def = manager.getBundle(bundleId);
                        if (def == null) {
                            openMain(player);
                            return;
                        }
                        def.getRewards().add(message);
                        manager.saveBundleToConfig(def);
                        player.sendMessage(ApexTheme.prefix("&aAdded reward."));
                        openEditor(player, bundleId);
                        break;
                    }
                    case GIVE_TEAM: {
                        Clan clan = plugin.getClanManager().getClanByName(message);
                        if (clan == null) {
                            player.sendMessage(ApexTheme.prefix("&cTeam not found: &f" + message));
                            return;
                        }
                        manager.giveToTeam(clan, bundleId, player);
                        openEditor(player, bundleId);
                        break;
                    }
                    case RESET_TEAM: {
                        Clan clan = plugin.getClanManager().getClanByName(message);
                        if (clan == null) {
                            player.sendMessage(ApexTheme.prefix("&cTeam not found: &f" + message));
                            return;
                        }
                        if (manager.resetClaim(clan, bundleId)) {
                            player.sendMessage(ApexTheme.prefix("&aReset claim for &f" + clan.getName()
                                    + " &aon &f" + bundleId + "&a."));
                        } else {
                            player.sendMessage(ApexTheme.prefix("&eThat team had no claim recorded for &f"
                                    + bundleId + "&e."));
                        }
                        openEditor(player, bundleId);
                        break;
                    }
                    default:
                        break;
                }
            }
        });
    }

    private void giveItem(Player player, TeamBundleManager manager, String bundleId) {
        ItemStack item = manager.createBundleItem(bundleId);
        if (item == null) {
            player.sendMessage(ApexTheme.prefix("&cCould not create item."));
            return;
        }
        Map<Integer, ItemStack> overflow = player.getInventory().addItem(item);
        if (!overflow.isEmpty()) {
            for (ItemStack left : overflow.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), left);
            }
        }
        player.sendMessage(ApexTheme.prefix("&aGave yourself &f" + bundleId + " &abundle item."));
        player.playSound(player.getLocation(), Sound.ITEM_PICKUP, 1f, 1.2f);
    }

    private void beginAwait(Player player, String bundleId, Awaiting awaiting) {
        AdminSession session = session(player);
        session.focusBundleId = bundleId;
        session.awaiting = awaiting;
    }

    private AdminSession session(Player player) {
        AdminSession session = sessions.get(player.getUniqueId());
        if (session == null) {
            session = new AdminSession();
            sessions.put(player.getUniqueId(), session);
        }
        return session;
    }

    private ItemStack buildBundleIcon(TeamBundleManager manager, TeamBundleManager.BundleDefinition def) {
        ItemStack item = manager.createBundleItem(def.getId());
        if (item == null) {
            return named(Material.ENDER_CHEST, def.getDisplayName(), "&cInvalid");
        }
        ItemMeta meta = item.getItemMeta();
        List<String> lore = meta.hasLore() ? new ArrayList<String>(meta.getLore()) : new ArrayList<String>();
        lore.add("");
        lore.add(ChatUtil.color("&8ID: &f" + def.getId()));
        lore.add(ChatUtil.color("&eLeft-click &7editor"));
        lore.add(ChatUtil.color("&eShift-left &7give to team"));
        lore.add(ChatUtil.color("&eShift-right &7get item"));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack named(Material material, String name, String... loreLines) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        List<String> lore = new ArrayList<String>();
        for (String line : loreLines) {
            lore.add(ChatUtil.color(line));
        }
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }
}
