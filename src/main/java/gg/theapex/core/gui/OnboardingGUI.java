package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.Bukkit;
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
import java.util.List;

/**
 * Short first-join walkthrough. Spawn → drop → shop → fight.
 */
public final class OnboardingGUI implements Listener {

    public static final String TITLE_PREFIX = ChatUtil.color("&8Guide &8» ");

    private static final int SLOT_CONTENT = 22;
    private static final int SLOT_TRY = 31;
    private static final int SLOT_BACK = 45;
    private static final int SLOT_SKIP = 49;
    private static final int SLOT_NEXT = 53;

    private final ApexCore plugin;

    public OnboardingGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public static final class Holder implements InventoryHolder {
        final int step;

        Holder(int step) {
            this.step = step;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public enum Step {
        WELCOME(0, "Welcome", "&6Welcome", Material.NETHER_STAR),
        GEAR(1, "Gear", "&aGear", Material.DIAMOND_CHESTPLATE),
        WARZONE(2, "Warzone", "&cWarzone", Material.DIAMOND_SWORD),
        SHOP(3, "Shop", "&6Shop", Material.GOLD_INGOT),
        TEAM(4, "Teams", "&eTeams", Material.GOLD_HELMET),
        EVENTS(5, "Events", "&6Events", Material.WATCH),
        GO(6, "Go", "&aGo", Material.EMERALD);

        final int index;
        final String label;
        final String titleColor;
        final Material icon;

        Step(int index, String label, String titleColor, Material icon) {
            this.index = index;
            this.label = label;
            this.titleColor = titleColor;
            this.icon = icon;
        }

        static Step of(int index) {
            for (Step step : values()) {
                if (step.index == index) return step;
            }
            return WELCOME;
        }
    }

    public boolean isOnboardingTitle(String title) {
        return title != null && title.startsWith(TITLE_PREFIX);
    }

    public void open(Player player, int stepIndex) {
        if (!plugin.getConfig().getBoolean("onboarding.enabled", true)) {
            plugin.getGuideGUI().openHub(player);
            return;
        }
        Step step = Step.of(stepIndex);
        Inventory inv = Bukkit.createInventory(new Holder(step.index), 54,
                TITLE_PREFIX + ChatUtil.color(step.titleColor));

        fillFrame(inv);
        inv.setItem(SLOT_CONTENT, stepIcon(step));

        if (step.index > 0) {
            inv.setItem(SLOT_BACK, icon(Material.ARROW, "&eBack"));
        }
        if (step.index < Step.GO.index) {
            inv.setItem(SLOT_SKIP, icon(Material.PAPER, "&7Skip", "&7Smaller bonus"));
            inv.setItem(SLOT_NEXT, icon(Material.ARROW, "&aNext"));
        } else {
            inv.setItem(SLOT_NEXT, icon(Material.EMERALD, "&a&lFinish", "&7Take the bonus"));
        }

        String tryCommand = tryCommandFor(step);
        if (tryCommand != null && !tryCommand.isEmpty()) {
            inv.setItem(SLOT_TRY, icon(Material.CHEST, "&e" + tryCommand, "&7Open"));
        }

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CLICK, 0.35f, 1.3f);
    }

    public void skip(Player player) {
        boolean reward = plugin.getConfig().getBoolean("onboarding.skip-reward-enabled", true);
        complete(player, reward, true);
    }

    public void complete(Player player, boolean withReward) {
        complete(player, withReward, false);
    }

    private void complete(Player player, boolean withReward, boolean skipped) {
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        if (data != null) {
            data.setOnboardingComplete(true);
            plugin.getPlayerDataManager().saveData(player.getUniqueId());
        }

        if (withReward) {
            double money = skipped
                    ? plugin.getConfig().getDouble("onboarding.skip-reward-money", 100.0D)
                    : plugin.getConfig().getDouble("onboarding.complete-reward-money", 250.0D);
            if (plugin.getConfig().getBoolean("onboarding.complete-reward-enabled", true) && money > 0) {
                plugin.getEconomyManager().deposit(player, money);
                player.sendMessage(ChatUtil.channel("GUIDE")
                        + ChatUtil.color("&a$" + String.format("%,.0f", money)));
            }
        }

        if (skipped) {
            player.sendMessage(ChatUtil.channel("GUIDE")
                    + ChatUtil.color("&7Skipped. &e/guide &7if you need it."));
        } else {
            String msg = plugin.getConfig().getString("onboarding.complete-message",
                    "&7Done. &e/guide &7if you need it.");
            player.sendMessage(ChatUtil.channel("GUIDE") + ChatUtil.color(msg));
        }

        String fight = plugin.getConfig().getString("onboarding.go-fight-message",
                "&7Walk forward from spawn and &cdrop in&7.");
        player.sendMessage(ChatUtil.channel("GUIDE") + ChatUtil.color(fight));

        player.playSound(player.getLocation(), Sound.LEVEL_UP, 0.5f, 1.2f);
        TitleUtils.sendActionBar(player, ChatUtil.color(fight));

        if (!skipped && plugin.getConfig().getBoolean("onboarding.complete-open-hub", false)) {
            plugin.getGuideGUI().openHub(player);
        }
    }

    public boolean needsOnboarding(Player player) {
        if (!plugin.getConfig().getBoolean("onboarding.enabled", true)) return false;
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        return data == null || !data.isOnboardingComplete();
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder)) return;

        event.setCancelled(true);
        Player player = (Player) event.getWhoClicked();
        if (event.getCurrentItem() == null || event.getCurrentItem().getType() == Material.AIR) return;

        Holder holder = (Holder) event.getView().getTopInventory().getHolder();
        int slot = event.getSlot();
        player.playSound(player.getLocation(), Sound.CLICK, 0.4f, 1.25f);

        if (slot == SLOT_BACK) {
            open(player, Math.max(0, holder.step - 1));
            return;
        }
        if (slot == SLOT_SKIP) {
            player.closeInventory();
            skip(player);
            return;
        }
        if (slot == SLOT_NEXT) {
            if (holder.step >= Step.GO.index) {
                player.closeInventory();
                complete(player, true);
            } else {
                open(player, holder.step + 1);
            }
            return;
        }
        if (slot == SLOT_TRY) {
            String cmd = tryCommandFor(Step.of(holder.step));
            if (cmd != null && !cmd.isEmpty()) {
                player.closeInventory();
                player.performCommand(cmd.startsWith("/") ? cmd.substring(1) : cmd);
            }
        }
    }

    private String[] bodyFor(Step step) {
        switch (step) {
            case WELCOME:
                return new String[] {
                        "&7You're on Teams.",
                        "&7Kill players. Spend gold. Join a team."
                };
            case GEAR:
                return new String[] {
                        "&7You spawned in diamond. No enchants.",
                        "&7Die once and &e/kit &7is iron."
                };
            case WARZONE:
                return new String[] {
                        "&7Spawn is safe.",
                        warzoneHint(),
                        "&7Kills pay. Combat tag is real."
                };
            case SHOP:
                return new String[] {
                        "&e/shop &7books, food, pots",
                        "&e/ah &7player listings",
                        "&e/fix"
                };
            case TEAM:
                return new String[] {
                        "&e/team create <name>",
                        "&e/team vault",
                        "&e/team top",
                        "",
                        "&7Fight first if you want."
                };
            case EVENTS:
                return new String[] {
                        "&7When chat says KOTH is live:",
                        "&e/koth",
                        "&e/rewards &7daily"
                };
            case GO:
                return new String[] {
                        "&7That's it. Drop in.",
                        "",
                        "&e/guide",
                        "&e/rules",
                        "&9discord.gg/theapex"
                };
            default:
                return new String[] { "&7..." };
        }
    }

    private String warzoneHint() {
        return plugin.getConfig().getString("onboarding.warzone-direction-hint",
                "&7Walk forward from spawn and &cdrop in&7.");
    }

    private String tryCommandFor(Step step) {
        switch (step) {
            case SHOP:
                return "/shop";
            case TEAM:
                return "/team";
            case EVENTS:
                return "/rewards";
            case WARZONE:
                String warp = plugin.getConfig().getString("onboarding.warzone-try-command", "");
                return warp == null || warp.trim().isEmpty() ? null : warp;
            default:
                return null;
        }
    }

    private ItemStack stepIcon(Step step) {
        List<String> lines = new ArrayList<String>();
        String[] body = bodyFor(step);
        for (int i = 0; i < body.length; i++) {
            lines.add(body[i]);
        }
        lines.add("");
        lines.add("&8" + (step.index + 1) + "/" + Step.values().length);
        return icon(step.icon, step.titleColor + "&l" + step.label, lines.toArray(new String[lines.size()]));
    }

    private void fillFrame(Inventory inv) {
        ItemStack filler = pane((short) 7);
        ItemStack edge = pane((short) 15);
        for (int i = 0; i < 54; i++) {
            inv.setItem(i, filler);
        }
        for (int i = 0; i < 9; i++) inv.setItem(i, edge);
        for (int i = 45; i < 54; i++) inv.setItem(i, edge);
        for (int r = 1; r <= 4; r++) {
            inv.setItem(r * 9, edge);
            inv.setItem(r * 9 + 8, edge);
        }
    }

    private static ItemStack pane(short data) {
        ItemStack g = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta m = g.getItemMeta();
        m.setDisplayName(" ");
        g.setItemMeta(m);
        return g;
    }

    private static ItemStack icon(Material mat, String name, String... lore) {
        ItemStack it = new ItemStack(mat, 1);
        ItemMeta meta = it.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        List<String> lines = new ArrayList<String>();
        if (lore != null) {
            for (int i = 0; i < lore.length; i++) {
                String s = lore[i];
                if (s == null || s.isEmpty()) {
                    lines.add("");
                } else {
                    lines.add(ChatUtil.color(s));
                }
            }
        }
        meta.setLore(lines);
        it.setItemMeta(meta);
        return it;
    }
}
