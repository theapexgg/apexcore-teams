package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.commands.AuctionCommand;
import gg.theapex.core.commands.EnchantListCommand;
import gg.theapex.core.commands.GuideCommand;
import gg.theapex.core.commands.RanksCommand;
import gg.theapex.core.commands.SetsCommand;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.CoinflipGame;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.duels.DuelKitSelectorGUI;
import gg.theapex.core.gui.*;
import gg.theapex.core.gui.TournamentSpectateGUI;
import gg.theapex.core.gui.TournamentArenaGUI;
import gg.theapex.core.gui.TournamentPrizeEditorGUI;
import gg.theapex.core.gui.ClanWarAdminGUI;
import gg.theapex.core.managers.ClanManager;
import gg.theapex.core.managers.KitManager;
import gg.theapex.core.gui.ReportGUI;
import gg.theapex.core.managers.ReportManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public class GUIListener implements Listener {

    private final ApexCore plugin;
    private final RetentionGUI retentionGUI;

    // Events are sync; HashMap is faster and safe for local state.
    private final Map<UUID, Long> clickCooldown = new HashMap<>();
    // Add alongside clickCooldown map
    private final Map<UUID, Integer> reportStaffPages = new HashMap<>();
    private final Map<UUID, String> reportDetailContext = new HashMap<>();


    public static final String DUEL_GUI_PREFIX = ChatColor.RED + "" + ChatColor.BOLD + "DUEL";
    private final String INV_INVENTORY_PREFIX = "'s Inventory";

    public GUIListener(ApexCore plugin) {
        this.plugin = plugin;
        this.retentionGUI = new RetentionGUI(plugin);
    }

    /**
     * Prevents memory leaks by clearing cached states when a player leaves.
     */
    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        clickCooldown.remove(uuid);
        reportStaffPages.remove(uuid);
        reportDetailContext.remove(uuid);
        // Also clean up any pending resolve input
        plugin.getResolveInputMap().remove(uuid);
    }

    /**
     * O(1) GC-Free Cooldown Check. Avoids spawning Runnables for every click.
     */
    private boolean onCooldown(Player p) {
        long now = System.currentTimeMillis();
        long last = clickCooldown.getOrDefault(p.getUniqueId(), 0L);
        if (now - last < 300L) {
            return true;
        }

        clickCooldown.put(p.getUniqueId(), now);
        return false;
    }

    private boolean isProtectedGuiTitle(String title) {
        if (title == null) return false;

        if (title.startsWith(ChatColor.GOLD + "Vault #")) return false;
        if (title.equals("Enchant")) return false; // Exact vanilla exception

        return title.equals(LeaderboardGUI.TITLE_MAIN) ||
                title.equals(LeaderboardGUI.TITLE_KILLS) ||
                title.equals(LeaderboardGUI.TITLE_KDR) ||
                title.equals(LeaderboardGUI.TITLE_STREAK) ||
                title.equals(LeaderboardGUI.TITLE_TARGET) ||
                title.equals(GuideCommand.GUI_MENU_TITLE) ||
                GuideGUI.HUB_TITLE.equals(title) ||
                (plugin.getGuideGUI() != null && plugin.getGuideGUI().isGuideTitle(title)) ||
                (plugin.getOnboardingGUI() != null && plugin.getOnboardingGUI().isOnboardingTitle(title)) ||
                title.equals(RanksCommand.GUI_MENU_TITLE) ||
                title.equals(VaultHubGUI.UI_TITLE) ||
                (plugin.getRulesGUI() != null && plugin.getRulesGUI().isRulesInventory(title)) ||
                title.equals(SetsCommand.GUI_MENU_TITLE) ||
                title.equals(KothGUI.TITLE) ||
                title.equals(KothSetupGUI.TITLE) ||
                title.equals(BossGUI.TITLE) ||
                title.equals(BossModuleEditorGUI.HUB_TITLE) ||
                title.equals(BossModuleEditorGUI.STATS_TITLE) ||
                title.equals(BossModuleEditorGUI.SPAWNS_TITLE) ||
                title.equals(BossModuleEditorGUI.SCHEDULE_TITLE) ||
                title.equals(BossModuleEditorGUI.ABILITIES_TITLE) ||
                title.equals(BossModuleEditorGUI.REWARDS_TITLE) ||
                title.equals(BossModuleEditorGUI.CONFIRM_DELETE_TITLE) ||
                title.startsWith(BossModuleEditorGUI.MODULE_TITLE_PREFIX) ||
                title.equals("Player Statistics") ||
                title.equals(StatsGUI.TITLE) ||
                title.equals(UpgradeGUI.TITLE) ||
                title.equals(SwordUpgradeGUI.TITLE) ||
                title.equals(EnchantRemovalGUI.TITLE) ||
                title.contains("Player Statistics") ||
                title.equals(ClanTopGUI.TITLE) ||
                title.equals(ClanContributionsGUI.TITLE) ||
                isClanAdminActionTitle(title) ||
                title.equals(ChatColor.YELLOW + "Flipping...") ||
                title.equals("Daily Quests & Missions") ||
                title.equals(BountyGUI.TITLE) ||
                title.equals(OutpostGUI.TITLE) ||
                title.equals(OutpostAdminGUI.HUB_TITLE) ||
                title.equals(OutpostAdminGUI.EDIT_TITLE) ||
                title.equals(OutpostAdminGUI.PICK_TITLE) ||
                title.equals(CoinflipGUI.TITLE) ||
                title.equals(ChatColor.DARK_GRAY + "High Stakes Coinflip") ||
                title.startsWith(DUEL_GUI_PREFIX) ||
                title.startsWith(EnchantListCommand.TITLE) ||
                title.equals(KitManager.HUB_TITLE) ||
                title.startsWith(KitManager.PREVIEW_PREFIX) ||
                title.contains("Kits") ||                          // UPDATED: Sub-GUIs support ("Basic Kits", "Donator Kits" etc.)
                title.equals(LotteryGUI.TITLE) ||
                title.equals(gg.theapex.core.managers.ItemCoinflipManager.GUI_TITLE) ||
                title.startsWith("Apex Pass") ||
                title.contains("RPS") ||
                title.contains("Quests") ||
                title.contains("Daily Quests") ||
                title.equals(RPSMenuGUI.TITLE) ||
                title.contains("High Stakes RPS") ||
                title.contains("Rock, Paper, Scissor") ||
                title.contains("Choose your Move!") ||
                title.equals(ChatColor.DARK_GRAY + "Enchantment List") ||
                title.equals(RetentionGUI.DAILY_TITLE) ||
                title.equals(RetentionGUI.PLAYTIME_TITLE) ||
                title.equals(GiftGUI.TITLE_INBOX) ||
                title.equals(ClanUpgradeGUI.TITLE) ||
                title.equals(TeamChallengeGUI.TITLE) ||
                title.startsWith("Enchant") ||
                title.contains("PREVIEW") || // Prevents shift-click dupes into Crates
                title.contains("OPENING") ||
                title.equals(TournamentSpectateGUI.TITLE) ||
                title.equals(TournamentArenaGUI.TITLE) ||
                title.startsWith(gg.theapex.core.gui.TournamentArenaEditGUI.TITLE_PREFIX) ||
                title.contains("APEX x PURE") ||
                title.startsWith(gg.theapex.core.gui.TournamentSpecialTeamGUI.TITLE_PREFIX) ||
                title.equals(TournamentKitEditorGUI.TITLE) ||
                title.startsWith(TournamentPrizeEditorGUI.LIST_TITLE) ||
                title.startsWith(TournamentPrizeEditorGUI.EDIT_TITLE_PREFIX) ||
                title.startsWith(DuelKitSelectorGUI.TITLE_PREFIX) ||
                title.equals(ClanWarAdminGUI.TITLE);
    }

    private static boolean isClanAdminActionTitle(String title) {
        String stripped = ChatColor.stripColor(title);
        if (stripped == null) return false;
        return stripped.startsWith("TEAM INSPECT")
                || stripped.startsWith("TEAM POINTS")
                || stripped.startsWith("TEAM BANK")
                || stripped.startsWith("POINT HISTORY")
                || stripped.startsWith("POINT BREAKDOWN");
    }

    /**
     * Executes GUI transitions safely on the next tick to prevent 1.8 cursor desyncs/item drops.
     */
    private void openSafe(Player p, Runnable task) {
        Bukkit.getScheduler().runTask(plugin, task);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView() == null || event.getView().getTopInventory() == null) return;
        String title = event.getView().getTitle();
        if (title == null) return;

        // EXPLOIT FIX: Ensure this isn't a physical chest renamed in an anvil
        if (event.getView().getTopInventory().getHolder() instanceof BlockState) return;

        org.bukkit.inventory.InventoryHolder topHolder = event.getView().getTopInventory().getHolder();

        // Gift compose: deposit slots must accept drags — GiftGUI.onComposeDrag enforces borders only
        if (topHolder instanceof GiftGUI.GiftComposeHolder) return;
        if (topHolder instanceof GiftGUI.GiftInboxHolder) return;
        if (topHolder instanceof GiftGUI.GiftStaffInboxHolder) return;
        if (topHolder instanceof AuctionCommand.StaffCollectionBinHolder) return;
        if (topHolder instanceof SetUpgradeGUI.SetUpgradeHolder) return;
        if (topHolder instanceof SwordUpgradeGUI.SwordUpgradeHolder) return;
        if (topHolder instanceof EnchantRemovalGUI.EnchantRemovalHolder) return;

        // Holder-routed protected GUIs (immune to title renames)
        boolean holderProtected = topHolder instanceof CoinflipRollGUI.RollHolder
                || topHolder instanceof VaultHubGUI.HubHolder
                || topHolder instanceof KitManager.HubGUIHolder
                || topHolder instanceof KitManager.SubGUIHolder
                || topHolder instanceof KitManager.PreviewGUIHolder
                || topHolder instanceof KitEditorGUI
                || topHolder instanceof KitLoadoutEditorGUI
                || topHolder instanceof KitSettingsGUI
                || topHolder instanceof DuelKitSelectorGUI.SelectorHolder
                || topHolder instanceof gg.theapex.core.duels.DuelResultGUI
                || ClanAdminGUI.isClanAdminInventory(event.getView().getTopInventory())
                || TeamAdminHubGUI.isTeamAdminHubInventory(event.getView().getTopInventory())
                || topHolder instanceof ClanPointHistoryGUI.HistoryHolder
                || topHolder instanceof ClanPointHistoryGUI.BreakdownHolder
                || topHolder instanceof ClanContributionsGUI.Holder
                || topHolder instanceof RPSMenuGUI;

        if (!holderProtected && !isProtectedGuiTitle(title)) return;

        int topSize = event.getView().getTopInventory().getSize();
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot < topSize) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player p = (Player) event.getWhoClicked();

        Inventory clickedInv = event.getClickedInventory();
        if (clickedInv == null || event.getView() == null) return;
        String title = event.getView().getTitle();
        if (title == null) return;

        if (event.getInventory() != null && event.getInventory().getType() == InventoryType.ENCHANTING) return;
        if (title.startsWith(ChatColor.GOLD + "Vault #")) return;
        if (event.getView().getTopInventory().getHolder() instanceof BlockState) return;

        // Gift compose/inbox: handled exclusively in GiftGUI
        if (event.getView().getTopInventory().getHolder() instanceof GiftGUI.GiftComposeHolder) return;
        if (event.getView().getTopInventory().getHolder() instanceof GiftGUI.GiftInboxHolder) return;
        if (event.getView().getTopInventory().getHolder() instanceof GiftGUI.GiftStaffInboxHolder) return;
        if (event.getView().getTopInventory().getHolder() instanceof AuctionCommand.StaffCollectionBinHolder) return;
        // Set upgrade: handled exclusively in SetUpgradeGUI (needs free item placement in input slot)
        if (event.getView().getTopInventory().getHolder() instanceof SetUpgradeGUI.SetUpgradeHolder) return;
        // Sword upgrade: handled exclusively in SwordUpgradeGUI (input slot uses vanilla transfer path)
        if (event.getView().getTopInventory().getHolder() instanceof SwordUpgradeGUI.SwordUpgradeHolder) return;
        // Enchant removal: handled exclusively in EnchantRemovalGUI
        if (event.getView().getTopInventory().getHolder() instanceof EnchantRemovalGUI.EnchantRemovalHolder) return;

        // Tournament arena CRUD: handled exclusively in TournamentArenaGUIHandler
        if (event.getView().getTopInventory().getHolder() instanceof TournamentArenaGUI) return;
        if (event.getView().getTopInventory().getHolder() instanceof gg.theapex.core.gui.TournamentSpecialGUI) return;
        if (event.getView().getTopInventory().getHolder() instanceof gg.theapex.core.gui.TournamentSpecialTeamGUI) return;

        // Tournament kit editor: dedicated handler
        if (event.getView().getTopInventory().getHolder() instanceof TournamentKitEditorGUI) return;
        if (event.getView().getTopInventory().getHolder() instanceof TournamentKitLoadoutGUI) return;
        if (event.getView().getTopInventory().getHolder() instanceof TournamentPrizeEditorGUI) return;
        if (event.getView().getTopInventory().getHolder() instanceof DuelKitSelectorGUI.SelectorHolder) return;

        // Coinflip roll animation: cancel ALL clicks (no own listener exists)
        if (event.getView().getTopInventory().getHolder() instanceof CoinflipRollGUI.RollHolder) {
            event.setCancelled(true);
            return;
        }

        final boolean protectedGui = isProtectedGuiTitle(title)
                || ClanAdminGUI.isClanAdminInventory(event.getView().getTopInventory())
                || event.getView().getTopInventory().getHolder() instanceof ClanPointHistoryGUI.HistoryHolder
                || event.getView().getTopInventory().getHolder() instanceof ClanPointHistoryGUI.BreakdownHolder
                || event.getView().getTopInventory().getHolder() instanceof ClanContributionsGUI.Holder;

        if (protectedGui && onCooldown(p)) {
            event.setCancelled(true);
            return;
        }

        final boolean topInventoryClick = clickedInv.equals(event.getView().getTopInventory());
        ItemStack item = event.getCurrentItem();

        // ─────────────────────────────────────────────────────────────────────
        // REPORT HOLDER-BASED ROUTING — must be BEFORE the topInventoryClick
        // check because clicks on GUI buttons ARE top-inventory clicks.
        // ─────────────────────────────────────────────────────────────────────
        org.bukkit.inventory.InventoryHolder topHolder =
                event.getView().getTopInventory().getHolder();

        if (topHolder instanceof ReportGUI.TypeSelectHolder) {
            event.setCancelled(true);
            if (!topInventoryClick || item == null) return;

            ReportGUI.TypeSelectHolder h = (ReportGUI.TypeSelectHolder) topHolder;

            if (item.getType() == Material.SKULL_ITEM) return;
            if (!item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return;

            String displayName = ChatColor.stripColor(item.getItemMeta().getDisplayName());
            ReportManager.ReportType selectedType = null;
            for (ReportManager.ReportType type : ReportManager.ReportType.values()) {
                if (displayName.equalsIgnoreCase(type.getDisplay())) {
                    selectedType = type;
                    break;
                }
            }
            if (selectedType == null) return;

            Player target = Bukkit.getPlayer(h.getTargetUUID());
            if (target == null) {
                p.closeInventory();
                p.sendMessage(ChatUtil.color(ReportManager.PREFIX + "&c" + h.getTargetName() + " is no longer online."));
                return;
            }
            final ReportManager.ReportType finalType = selectedType;
            openSafe(p, () -> plugin.getReportGUI().openReasonSelect(p, h.getTargetUUID(), h.getTargetName(), finalType));
            return;
        }

        if (topHolder instanceof ReportGUI.ReasonSelectHolder) {
            event.setCancelled(true);
            if (!topInventoryClick || item == null) return;

            ReportGUI.ReasonSelectHolder h = (ReportGUI.ReasonSelectHolder) topHolder;

            if (item.getType() == Material.ARROW) {
                Player target = Bukkit.getPlayer(h.getTargetUUID());
                if (target != null) {
                    openSafe(p, () -> plugin.getReportGUI().openTypeSelect(p, target));
                } else {
                    p.closeInventory();
                    p.sendMessage(ChatUtil.color(ReportManager.PREFIX + "&c" + h.getTargetName() + " is no longer online."));
                }
                return;
            }
            if (item.getType() != Material.BOOK) return;
            if (!item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return;

            String reason = ChatColor.stripColor(item.getItemMeta().getDisplayName());
            Player target = Bukkit.getPlayer(h.getTargetUUID());
            if (target == null) {
                p.closeInventory();
                p.sendMessage(ChatUtil.color(ReportManager.PREFIX + "&c" + h.getTargetName() + " is no longer online."));
                return;
            }
            p.closeInventory();
            ReportManager.SubmitResult result =
                    plugin.getReportManager().submitReport(p, target, h.getType(), reason);
            switch (result) {
                case SUCCESS:
                    p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);
                    break;
                case SELF_REPORT:
                    p.sendMessage(ChatUtil.color(ReportManager.PREFIX + "&cYou cannot report yourself."));
                    p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                    break;
                case STAFF_TARGET:
                    p.sendMessage(ChatUtil.color(ReportManager.PREFIX + "&cYou cannot report staff members."));
                    p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                    break;
                case ON_COOLDOWN:
                    long secs = plugin.getReportManager().getRemainingCooldown(p.getUniqueId());
                    p.sendMessage(ChatUtil.color(ReportManager.PREFIX + "&cPlease wait &f" + secs + "s &cbefore reporting again."));
                    p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                    break;
                case DUPLICATE:
                    p.sendMessage(ChatUtil.color(ReportManager.PREFIX + "&cYou already have an open report against &f" + target.getName() + "&c."));
                    p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                    break;
            }
            return;
        }

        if (topHolder instanceof ReportGUI.StaffGUIHolder) {
            event.setCancelled(true);
            if (!topInventoryClick) return;
            if (!p.hasPermission("apex.staff")) return;
            if (item == null) return;

            ReportGUI.StaffGUIHolder h = (ReportGUI.StaffGUIHolder) topHolder;
            int currentPage = h.getPage();

            if (!item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return;
            String name = ChatColor.stripColor(item.getItemMeta().getDisplayName());

            if (item.getType() == Material.ARROW) {
                if (name.startsWith("Next")) {
                    int next = currentPage + 1;
                    reportStaffPages.put(p.getUniqueId(), next);
                    openSafe(p, () -> plugin.getReportGUI().openStaffGUI(p, next));
                } else if (name.startsWith("Previous")) {
                    int prev = Math.max(0, currentPage - 1);
                    reportStaffPages.put(p.getUniqueId(), prev);
                    openSafe(p, () -> plugin.getReportGUI().openStaffGUI(p, prev));
                }
                return;
            }
            if (item.getType() != Material.WOOL) return;

            String reportId = ReportGUI.extractReportId(item);
            if (reportId == null) return;
            ReportManager.Report report = plugin.getReportManager().getReport(reportId);
            if (report == null) return;

            ClickType click = event.getClick();
            if (click == ClickType.SHIFT_LEFT || click == ClickType.SHIFT_RIGHT) {
                plugin.getReportManager().dismissReport(p, reportId, "Dismissed via GUI");
                p.playSound(p.getLocation(), Sound.CLICK, 1f, 0.8f);
                openSafe(p, () -> plugin.getReportGUI().openStaffGUI(p, currentPage));
            } else if (click == ClickType.RIGHT) {
                reportDetailContext.put(p.getUniqueId(), reportId);
                reportStaffPages.put(p.getUniqueId(), currentPage);
                openSafe(p, () -> plugin.getReportGUI().openDetailGUI(p, report));
            } else {
                plugin.getReportManager().handleReport(p, reportId);
                p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 1.5f);
                openSafe(p, () -> plugin.getReportGUI().openStaffGUI(p, currentPage));
            }
            return;
        }

        if (topHolder instanceof ReportGUI.DetailGUIHolder) {
            event.setCancelled(true);
            if (!topInventoryClick) return;
            if (!p.hasPermission("apex.staff")) return;
            if (item == null || !item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return;

            ReportGUI.DetailGUIHolder h = (ReportGUI.DetailGUIHolder) topHolder;
            String reportId = h.getReportId();
            ReportManager.Report report = plugin.getReportManager().getReport(reportId);
            if (report == null) { p.closeInventory(); return; }

            int currentPage = reportStaffPages.getOrDefault(p.getUniqueId(), 0);
            String name = ChatColor.stripColor(item.getItemMeta().getDisplayName());

            switch (name) {
                case "Handle Report":
                    plugin.getReportManager().handleReport(p, reportId);
                    p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);
                    openSafe(p, () -> plugin.getReportGUI().openDetailGUI(p, report));
                    break;
                case "Resolve Report":
                    p.closeInventory();
                    p.sendMessage(ChatUtil.color(ReportManager.PREFIX
                            + "&7Type your &fresolution note &7in chat. Type &ccancel &7to abort."));
                    plugin.getResolveInputMap().put(p.getUniqueId(), reportId);
                    break;
                case "Dismiss Report":
                    plugin.getReportManager().dismissReport(p, reportId, "Dismissed via GUI");
                    p.playSound(p.getLocation(), Sound.CLICK, 1f, 0.8f);
                    reportDetailContext.remove(p.getUniqueId());
                    openSafe(p, () -> plugin.getReportGUI().openStaffGUI(p, currentPage));
                    break;
                case "Teleport to Target":
                    Player tpTarget = Bukkit.getPlayer(report.getTargetUUID());
                    if (tpTarget != null) {
                        p.closeInventory();
                        p.teleport(tpTarget.getLocation());
                        p.sendMessage(ChatUtil.color(ReportManager.PREFIX + "&aTeleported to &f" + tpTarget.getName() + "&a."));
                        p.playSound(p.getLocation(), Sound.ENDERMAN_TELEPORT, 1f, 1f);
                    } else {
                        p.sendMessage(ChatUtil.color(ReportManager.PREFIX + "&cTarget is no longer online."));
                        p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                    }
                    break;
                case "Back to Reports":
                    reportDetailContext.remove(p.getUniqueId());
                    openSafe(p, () -> plugin.getReportGUI().openStaffGUI(p, currentPage));
                    break;
            }
            return;
        }
        // ─────────────────────────────────────────────────────────────────────
        // END REPORT ROUTING
        // ─────────────────────────────────────────────────────────────────────

        // Now handle non-top-inventory clicks (player inventory while a menu is open).
        if (!topInventoryClick) {
            org.bukkit.inventory.InventoryHolder menuHolder =
                    event.getView().getTopInventory() != null
                            ? event.getView().getTopInventory().getHolder()
                            : null;

            // Kit preview/menus: block ALL player-inventory clicks — double-click "collect"
            // matching stacks from the top GUI into the player's inventory (dupe vector).
            if (menuHolder instanceof KitManager.HubGUIHolder
                    || menuHolder instanceof KitManager.SubGUIHolder
                    || menuHolder instanceof KitManager.PreviewGUIHolder
                    || menuHolder instanceof KitEditorGUI
                    || menuHolder instanceof KitLoadoutEditorGUI
                    || menuHolder instanceof KitSettingsGUI
                    || menuHolder instanceof gg.theapex.core.duels.DuelResultGUI) {
                event.setCancelled(true);
                return;
            }

            // Gift compose: block double-click collect; shift-click into deposit stays allowed in GiftGUI.
            if (menuHolder instanceof GiftGUI.GiftComposeHolder
                    && event.getClick() == ClickType.DOUBLE_CLICK) {
                event.setCancelled(true);
                return;
            }

            String strippedTitle = ChatColor.stripColor(title);
            if (strippedTitle != null) {
                String upper = strippedTitle.toUpperCase(Locale.ROOT);
                if (upper.contains("PREVIEW") || upper.contains("OPENING")) {
                    event.setCancelled(true);
                    return;
                }
            }

            if (title.endsWith(INV_INVENTORY_PREFIX)) {
                event.setCancelled(true);
                return;
            }
            if (ClanAdminGUI.isClanAdminInventory(event.getView().getTopInventory())
                    || TeamAdminHubGUI.isTeamAdminHubInventory(event.getView().getTopInventory())) {
                event.setCancelled(true);
                return;
            }
            if (title.equals(LotteryGUI.TITLE) && event.isShiftClick()) {
                event.setCancelled(true);
                p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 0.8f);
                return;
            }
            if (protectedGui) {
                event.setCancelled(true);
            }
            return;
        }


        if (title.endsWith(INV_INVENTORY_PREFIX) || title.equals(ChatColor.YELLOW + "Flipping...") || title.startsWith("Choose")) {
            event.setCancelled(true);
            return;
        }

        // CRATES — block clicks during roll; preview menus support paged reward browsing.
        if (title.contains("PREVIEW") || title.contains("OPENING")) {
            event.setCancelled(true);
            if (CratePreviewGUI.isPreviewInventory(event.getView().getTopInventory())) {
                boolean inTopPreview = event.getClickedInventory() != null
                        && event.getClickedInventory().equals(event.getView().getTopInventory());
                if (inTopPreview && CratePreviewGUI.handlePreviewClick(p, event.getSlot(), plugin.getCrateManager())) {
                    return;
                }

                // Keep the existing key-click preview shortcut for keys in the player inventory.
                ItemStack current = event.getCurrentItem();
                if (current != null && current.getType() == Material.TRIPWIRE_HOOK && current.hasItemMeta()) {
                    Crate crate = plugin.getCrateManager().getCrateByKey(current);
                    if (crate != null) {
                        p.closeInventory();
                        openSafe(p, () -> CratePreviewGUI.open(p, crate));
                    }
                }
            }
            return;
        }

        // ----------------------------------------------------
        // KITS (UPDATED FOR NEW NESTED GUI HOLDERS)
        // ----------------------------------------------------
        // Use the TOP inventory holder for GUI routing. Using event.getInventory()
        // can be context-sensitive; top holder is deterministic for menu clicks.
        org.bukkit.inventory.InventoryHolder invHolder =
                event.getView().getTopInventory() != null
                        ? event.getView().getTopInventory().getHolder()
                        : null;

        if (invHolder instanceof KitManager.HubGUIHolder ||
                invHolder instanceof KitManager.SubGUIHolder ||
                invHolder instanceof KitManager.PreviewGUIHolder) {

            event.setCancelled(true);

            // No item null-check needed — handleKitClick uses slot, not item reference
            // topInventoryClick is already guaranteed above; getSlot() is the
            // canonical top-inventory index for mapped GUI slots.
            plugin.getKitManager().handleKitClick(p, event.getSlot(), event.getClick(), invHolder);
            return;
        }

        // Team admin hub / inspect / points / bank / history — dedicated listeners own routing
        if (ClanAdminGUI.isClanAdminInventory(event.getView().getTopInventory())
                || TeamAdminHubGUI.isTeamAdminHubInventory(event.getView().getTopInventory())
                || invHolder instanceof ClanPointHistoryGUI.HistoryHolder
                || invHolder instanceof ClanPointHistoryGUI.BreakdownHolder) {
            return;
        }

        // ----------------------------------------------------

        if (!protectedGui) return;
        event.setCancelled(true);

        if (item == null || item.getType() == Material.AIR) return;

        // TEAM TOP — Series Week / Last Sunday filter
        if (title.equals(ClanTopGUI.TITLE)
                || invHolder instanceof ClanTopGUI.Holder) {
            if (event.getSlot() == ClanTopGUI.SLOT_FILTER) {
                ClanTopGUI.Mode current = ClanTopGUI.Mode.SERIES;
                if (invHolder instanceof ClanTopGUI.Holder) {
                    current = ((ClanTopGUI.Holder) invHolder).getMode();
                }
                final ClanTopGUI.Mode next = ClanTopGUI.toggleMode(current);
                p.playSound(p.getLocation(), Sound.CLICK, 1f, 1.2f);
                openSafe(p, () -> ClanTopGUI.open(p, next));
            }
            return;
        }

        // TEAM CONTRIBUTIONS — own roster Season / Weekly
        if (title.equals(ClanContributionsGUI.TITLE)
                || invHolder instanceof ClanContributionsGUI.Holder) {
            if (!(invHolder instanceof ClanContributionsGUI.Holder)) return;
            ClanContributionsGUI.Holder ch = (ClanContributionsGUI.Holder) invHolder;
            if (event.getSlot() == ClanContributionsGUI.SLOT_FILTER) {
                Clan clan = plugin.getClanManager() != null
                        ? plugin.getClanManager().getClanById(ch.getClanId())
                        : null;
                if (clan == null || clan.getRole(p.getUniqueId()) == null) {
                    p.sendMessage(ChatUtil.color("&cX &7Your team only."));
                    p.closeInventory();
                    return;
                }
                final ClanContributionsGUI.Mode next = ClanContributionsGUI.toggleMode(ch.getMode());
                final Clan openClan = clan;
                p.playSound(p.getLocation(), Sound.CLICK, 1f, 1.2f);
                openSafe(p, () -> ClanContributionsGUI.open(p, openClan, next));
            }
            return;
        }

        // CLAN UPGRADE — route by slot index (Material routing does not scale)
        if (title.equals(ClanUpgradeGUI.TITLE)) {
            Clan clan = plugin.getClanManager().getClanByPlayer(p);
            if (clan == null) {
                p.closeInventory();
                return;
            }

            int slot = event.getSlot();
            if (ClanUpgradeGUI.isNametagSlot(slot)) {
                if (plugin.getClanManager().purchaseNametagColor(p, clan)) {
                    p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1f);
                    String colorName = ChatColor.getByChar(clan.getNametagColorCode().charAt(0)) != null
                            ? ChatColor.getByChar(clan.getNametagColorCode().charAt(0)).name().toLowerCase().replace('_', ' ')
                            : clan.getNametagColorCode();
                    p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                            "&6&l» &7Nametag colour set to §" + clan.getNametagColorCode() + colorName + "&7."));
                    openSafe(p, () -> new ClanUpgradeGUI(plugin).open(p, clan));
                } else {
                    p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                    p.sendMessage(ChatColor.RED + "Insufficient team funds ($5,000 required).");
                }
                return;
            }

            gg.theapex.core.clans.TeamUpgrade upgrade = ClanUpgradeGUI.upgradeAtSlot(slot);
            if (upgrade == null) return;

            int cost = plugin.getClanManager().getUpgradeCost(upgrade);
            String error = plugin.getClanManager().purchaseUpgrade(p, clan, upgrade);
            if (error == null) {
                p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1f);
                p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                        "&a&l✔ &7Purchased &b" + upgrade.getDisplayName()
                                + " &7for &b" + cost + " Team Tokens&7."));
                openSafe(p, () -> new ClanUpgradeGUI(plugin).open(p, clan));
            } else {
                p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                p.sendMessage(ChatColor.RED + error);
            }
            return;
        }

        // TEAM CHALLENGES
        if (title.equals(TeamChallengeGUI.TITLE)) {
            Clan clan = plugin.getClanManager().getClanByPlayer(p);
            if (clan == null) {
                p.closeInventory();
                return;
            }
            Integer index = TeamChallengeGUI.challengeIndexAtSlot(event.getSlot());
            if (index == null || plugin.getTeamChallengeManager() == null) return;

            String error = plugin.getTeamChallengeManager().claim(p, clan, index);
            if (error == null) {
                p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1f);
                openSafe(p, () -> new TeamChallengeGUI(plugin).open(p, clan));
            } else {
                p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                p.sendMessage(ChatColor.RED + error);
            }
            return;
        }

        // LEADERBOARDS
        if (title.equals(LeaderboardGUI.TITLE_MAIN)) {
            LeaderboardGUI gui = new LeaderboardGUI(plugin);
            int slot = event.getSlot();
            if (slot == 10 || slot == 12 || slot == 14 || slot == 16) {
                p.playSound(p.getLocation(), Sound.CLICK, 1f, 1f);
                String stat = (slot == 10) ? "kills" : (slot == 12) ? "kdr" : (slot == 14) ? "streak" : "target";
                openSafe(p, () -> gui.openLeaderboard(p, stat));
            }
            return;
        }

        // RETENTION & DAILY
        if (title.equals(RetentionGUI.DAILY_TITLE)) {
            int slot = event.getSlot();
            for (int daySlot : RetentionGUI.DAILY_SLOTS) {
                if (slot == daySlot) {
                    PlayerData data = plugin.getPlayerDataManager().getData(p);
                    plugin.getRetentionManager().ensureDailyStreakMatchesCalendar(p, data);
                    if (data != null && (slot - 10) == data.getDailyStreak()) {
                        plugin.getRetentionManager().tryClaimDaily(p);
                        openSafe(p, () -> retentionGUI.openDailyGUI(p));
                    } else {
                        p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                    }
                    return;
                }
            }
            if (slot == RetentionGUI.DAILY_PLAYTIME_BUTTON_SLOT) {
                p.playSound(p.getLocation(), Sound.CLICK, 1f, 1f);
                openSafe(p, () -> retentionGUI.openPlaytimeGUI(p));
            }
            return;
        }

        if (title.equals(RetentionGUI.PLAYTIME_TITLE)) {
            if (event.getSlot() == RetentionGUI.PLAYTIME_BACK_SLOT) {
                p.playSound(p.getLocation(), Sound.CLICK, 1f, 1f);
                openSafe(p, () -> retentionGUI.openDailyGUI(p));
                return;
            }
            int milestones = plugin.getRetentionManager().getPlaytimeMilestones().length;
            int shown = Math.min(milestones, RetentionGUI.PLAYTIME_REWARD_SLOTS.length);
            for (int i = 0; i < shown; i++) {
                if (event.getSlot() == RetentionGUI.PLAYTIME_REWARD_SLOTS[i]) {
                    plugin.getRetentionManager().claimPlaytimeReward(p, i);
                    openSafe(p, () -> retentionGUI.openPlaytimeGUI(p));
                    return;
                }
            }
            return;
        }

        // COINFLIP
        if (title.equals(CoinflipGUI.TITLE) || title.equals(ChatColor.DARK_GRAY + "High Stakes Coinflip")) {
            if (item.getType() == Material.SKULL_ITEM && item.getItemMeta() instanceof SkullMeta) {
                SkullMeta meta = (SkullMeta) item.getItemMeta();
                if (meta.hasOwner()) {
                    String creatorName = meta.getOwner();
                    CoinflipGame game = plugin.getCoinflipManager().getActiveGames().stream()
                            .filter(g -> g.getCreatorName().equalsIgnoreCase(creatorName))
                            .findFirst()
                            .orElse(null);

                    p.closeInventory();
                    if (game != null) {
                        openSafe(p, () -> plugin.getCoinflipManager().joinGame(p, game));
                    }
                }
            }
            return;
        }

        // OUTPOST GUI
        if (title.equals(OutpostGUI.TITLE)) {
            String outpostId = OutpostGUI.getOutpostIdFromItem(plugin, item);
            if (outpostId == null) return;

            // Refresh the GUI with latest data on any click
            p.playSound(p.getLocation(), Sound.CLICK, 1f, 1f);
            openSafe(p, () -> plugin.getOutpostGUI().open(p));
            return;
        }

        // ENCHANT LIST NAVIGATION + BOOK SHOP
        if (title.startsWith(EnchantListCommand.TITLE)) {
            event.setCancelled(true);
            int slot = event.getRawSlot();
            if (slot >= event.getInventory().getSize()) return; // bottom inv click

            if (slot == 11) openSafe(p, () -> plugin.getEnchantListCommand().openEnchantMenu(p, 1));
            else if (slot == 13) openSafe(p, () -> plugin.getEnchantListCommand().openEnchantMenu(p, 2));
            else if (slot == 15) openSafe(p, () -> plugin.getEnchantListCommand().openEnchantMenu(p, 3));
            else if (slot == EnchantListCommand.SLOT_BUY_COMMON) plugin.getEnchantListCommand().buyBook(p, 1);
            else if (slot == EnchantListCommand.SLOT_BUY_RARE) plugin.getEnchantListCommand().buyBook(p, 2);
            else if (slot == EnchantListCommand.SLOT_BUY_LEGENDARY) plugin.getEnchantListCommand().buyBook(p, 3);
            else if (slot == EnchantListCommand.getRecycleSlot()
                    && plugin.getEnchantRecycleGUI() != null) {
                openSafe(p, () -> plugin.getEnchantRecycleGUI().open(p));
            }
            return;
        }




        // LOTTERY -
        if (title.equals(LotteryGUI.TITLE)) {
            int slot = event.getSlot();
            int amount;

            if (slot == 11) {      // Buy 1 Ticket
                amount = 1;
            } else if (slot == 13) { // Buy 10 Tickets
                amount = 10;
            } else if (slot == 15) { // Buy MAX Tickets
                amount = Integer.MAX_VALUE; // Manager auto-calculates remaining allowance
            } else {
                amount = 0;
            }

            if (amount > 0) {
                plugin.getLotteryManager().buyTickets(p, amount);
                // Critical: Refresh GUI immediately after purchase to update % chance and remaining tickets
                openSafe(p, () -> new LotteryGUI(plugin.getLotteryManager(), p).open(p));
                p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 1.2f);
            }
            return;
        }

        // ITEM COINFLIP
        if (title.equals(gg.theapex.core.managers.ItemCoinflipManager.GUI_TITLE)) {
            event.setCancelled(true);
            int id = plugin.getItemCoinflipManager().getGameIdFromSlot(event.getSlot());
            if (id > 0) {
                p.closeInventory();
                openSafe(p, () -> plugin.getItemCoinflipManager().joinById(p, id));
            }
            return;
        }

    }
}