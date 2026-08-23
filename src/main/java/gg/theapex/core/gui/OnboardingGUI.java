package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.GuiTypography;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * First-session walkthrough — short path from spawn to first fight.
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
        GEAR(1, "Your Gear", "&aYour Gear", Material.DIAMOND_CHESTPLATE),
        WARZONE(2, "Warzone", "&cWarzone", Material.DIAMOND_SWORD),
        SHOP(3, "Earn & Spend", "&6Shop", Material.GOLD_INGOT),
        TEAM(4, "Teams", "&eTeams", Material.GOLD_HELMET),
        EVENTS(5, "Events", "&6Events", Material.WATCH),
        GO(6, "Go Fight", "&aGo Fight", Material.EMERALD);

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
        Holder holder = new Holder(step.index);
        Inventory inv = Bukkit.createInventory(holder, 54, TITLE_PREFIX + ChatUtil.color(step.titleColor));

        fillFrame(inv);
        inv.setItem(SLOT_CONTENT, stepIcon(step));

        if (step.index > 0) {
            inv.setItem(SLOT_BACK, button(Material.ARROW, "&eBack", "&7Previous step"));
        }
        if (step.index < Step.GO.index) {
            inv.setItem(SLOT_SKIP, button(Material.PAPER, "&7Skip tour",
                    "&7Finish early &8· &7smaller bonus"));
            inv.setItem(SLOT_NEXT, button(Material.ARROW, "&aNext", "&7Continue"));
        } else {
            inv.setItem(SLOT_NEXT, button(Material.EMERALD, "&a&lFinish", "&7Claim bonus and play"));
        }

        String tryCommand = tryCommandFor(step);
        if (tryCommand != null && !tryCommand.isEmpty()) {
            inv.setItem(SLOT_TRY, actionButton(tryLabelFor(step, tryCommand), tryCommand));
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
                        + ChatUtil.color("&7Starter bonus: &a$" + String.format("%,.0f", money)));
            }
        }

        if (skipped) {
            player.sendMessage(ChatUtil.channel("GUIDE")
                    + ChatUtil.color("&7Skipped the tour. Full reference: &e/guide"));
        } else {
            String msg = plugin.getConfig().getString("onboarding.complete-message",
                    "&7Tour complete! Use &e/guide &7anytime for more.");
            player.sendMessage(ChatUtil.channel("GUIDE") + ChatUtil.color(msg));
        }

        String fight = plugin.getConfig().getString("onboarding.go-fight-message",
                "&aYour turn &8· &7walk ahead from spawn and &cdrop into the warzone&7.");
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
            String cmd = readActionCommand(event.getCurrentItem());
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
                        "You joined the &cTeams &7realm &8— &7competitive KitPvP.",
                        "Kill players, earn gold, gear up, join a team.",
                        "",
                        GuiTypography.row("Season", "&e/team top &7ladder"),
                        GuiTypography.row("This tour", "&e~60 seconds"),
                        "",
                        GuiTypography.note("Reopen anytime with &e/guide start&7.")
                };
            case GEAR:
                return new String[] {
                        "Your &bwelcome loadout &7is already equipped.",
                        "",
                        GuiTypography.row("Armor", "&bDiamond &7&8· &7no enchants"),
                        GuiTypography.row("Weapon", "&fIron sword"),
                        GuiTypography.row("If you die", "&e/kit &7gives iron respawn gear"),
                        "",
                        GuiTypography.note("Buy Protection books in &e/shop &7next.")
                };
            case WARZONE:
                return new String[] {
                        "You are in a &asafe zone &7at spawn.",
                        "Player fights and loot happen in the &cwarzone&7.",
                        "",
                        GuiTypography.row("Get there", warzoneHint()),
                        GuiTypography.row("Earnings", "&aGold &7per kill"),
                        GuiTypography.row("Combat tag", "&cNo escape commands while fighting"),
                        "",
                        GuiTypography.note("Walk straight ahead and drop down when you finish.")
                };
            case SHOP:
                return new String[] {
                        "Gold from kills pays for upgrades.",
                        "",
                        GuiTypography.row("Shop", "&e/shop &7&8· &7books, food, basics"),
                        GuiTypography.row("Auctions", "&e/ah &7&8· &7player listings"),
                        GuiTypography.row("Repair", "&e/fix"),
                        "",
                        GuiTypography.note("Protection and Unbreaking are the first goals.")
                };
            case TEAM:
                return new String[] {
                        "Optional but strong on Teams.",
                        "",
                        GuiTypography.row("Create", "&e/team create <name>"),
                        GuiTypography.row("Shared bank", "&e/team vault"),
                        GuiTypography.row("Standings", "&e/team top"),
                        "",
                        GuiTypography.note("Do this when you are ready — fighting comes first.")
                };
            case EVENTS:
                return new String[] {
                        "Big rewards show up in chat.",
                        "",
                        GuiTypography.row("Look for", "&6KOTH &8» &aNow Live"),
                        GuiTypography.row("Then run", "&e/koth &7for info and coords"),
                        GuiTypography.row("Daily login", "&e/rewards"),
                        "",
                        GuiTypography.note("No event right now? Keep fighting — one will start.")
                };
            case GO:
                return new String[] {
                        "You are set for your first session.",
                        "",
                        GuiTypography.row("Need help later", "&e/guide"),
                        GuiTypography.row("Rules", "&e/rules"),
                        GuiTypography.row("Discord", "&9discord.gg/theapex"),
                        "",
                        GuiTypography.note("Click &aFinish &7for your starter bonus.")
                };
            default:
                return new String[] { "&7..." };
        }
    }

    private String warzoneHint() {
        return plugin.getConfig().getString("onboarding.warzone-direction-hint",
                "Walk straight ahead from spawn and &cdrop down &7into the warzone");
    }

    private String tryCommandFor(Step step) {
        switch (step) {
            case GEAR:
                return null;
            case WARZONE:
                return plugin.getConfig().getString("onboarding.warzone-try-command", "warp");
            case SHOP:
                return "/shop";
            case TEAM:
                return "/team";
            case EVENTS:
                return "/rewards";
            default:
                return null;
        }
    }

    private String tryLabelFor(Step step, String command) {
        switch (step) {
            case WARZONE:
                return "&eOpen /warp";
            case SHOP:
                return "&eOpen /shop";
            case TEAM:
                return "&eOpen /team";
            case EVENTS:
                return "&eOpen /rewards";
            default:
                return "&eTry " + command;
        }
    }

    private ItemStack stepIcon(Step step) {
        List<String> lore = new ArrayList<String>();
        lore.add(ChatUtil.color(GuiTypography.DIV));
        for (String line : bodyFor(step)) {
            if (line == null || line.isEmpty()) {
                lore.add("");
            } else {
                lore.add(ChatUtil.color(line));
            }
        }
        lore.add(ChatUtil.color(GuiTypography.DIV));
        lore.add(ChatUtil.color(GuiTypography.note("Step &f" + (step.index + 1)
                + " &8· &f" + Step.values().length)));

        ItemStack item = new ItemStack(step.icon, 1);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(step.titleColor + "&l " + step.label));
        meta.setLore(lore);
        meta.addEnchant(Enchantment.DURABILITY, 1, true);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack actionButton(String name, String command) {
        ItemStack item = button(Material.HOPPER, name, "&7Click to run");
        ItemMeta meta = item.getItemMeta();
        List<String> lore = meta.getLore();
        if (lore == null) lore = new ArrayList<String>();
        lore.add(ChatUtil.color("&0action:" + command));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static String readActionCommand(ItemStack item) {
        if (item == null || !item.hasItemMeta() || !item.getItemMeta().hasLore()) return null;
        for (String line : item.getItemMeta().getLore()) {
            String plain = ChatUtil.color(line);
            if (plain.startsWith("§0action:")) {
                return plain.substring("§0action:".length());
            }
        }
        return null;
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

    private static ItemStack button(Material mat, String name, String... lore) {
        ItemStack it = new ItemStack(mat, 1);
        ItemMeta meta = it.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        List<String> lines = new ArrayList<String>();
        for (String s : lore) {
            lines.add(ChatUtil.color(s));
        }
        meta.setLore(lines);
        it.setItemMeta(meta);
        return it;
    }
}
