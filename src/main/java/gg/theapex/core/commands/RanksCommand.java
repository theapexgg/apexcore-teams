package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.ItemBuilder;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/**
 * /ranks, /perks — what each paid rank unlocks (commands + features).
 */
public class RanksCommand implements CommandExecutor, Listener {

    public static final String GUI_MENU_TITLE = ChatUtil.color("&8▎ &6&lRANKS &8▎ &7Perks");
    private static final int SLOT_STORE = 40;

    private final ApexCore plugin;

    public static final class RanksMenuHolder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public RanksCommand(ApexCore plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatUtil.color("&cPlayers only."));
            return true;
        }
        open((Player) sender);
        return true;
    }

    public void open(Player player) {
        Inventory inv = Bukkit.createInventory(new RanksMenuHolder(), 54, GUI_MENU_TITLE);
        fillFrame(inv);

        int tier = getRankTier(player);

        inv.setItem(4, new ItemBuilder(Material.NETHER_STAR)
                .setName("&6&lRank Perks")
                .setLore(
                        "&7What each rank unlocks on this server.",
                        "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                        "&8┃ &e/ranks &7· &e/perks &7· &e/rank",
                        "&8┃ &7Your rank is highlighted below.",
                        "",
                        "&8▸ &7Buy / extend: &fstore.theapex.gg")
                .addGlow()
                .build());

        inv.setItem(13, buildYourCard(player, tier));

        if (tier < 0) {
            inv.setItem(19, rankItem(Material.IRON_CHESTPLATE, 0, tier,
                    "&b&lWARRIOR",
                    "&7Entry rank.",
                    "",
                    "&eCommands",
                    "&8┃ &e/kit &7— Warrior always-on, daily, weekly",
                    "&8┃ &e/reclaim &7— map starter keys",
                    "&8┃ &e/ec &7— 54-slot ender chest",
                    "&8┃ &e/pv &7— 3 personal vaults",
                    "&8┃ &e/fix &7— 1 free repair / day",
                    "",
                    "&aFeatures",
                    "&8┃ &7MobCoins &a1.25x",
                    "&8┃ &7Paid /fix: &a$450",
                    "",
                    "&8┃ &7Earn a 30d tag: &evote 5 times &8(once)"));
        } else {
            inv.setItem(19, rankItem(Material.IRON_CHESTPLATE, 0, tier,
                    "&b&lWARRIOR",
                    "&7Entry rank.",
                    "",
                    "&eCommands",
                    "&8┃ &e/kit &7— Warrior always-on, daily, weekly",
                    "&8┃ &e/reclaim &7— map starter keys",
                    "&8┃ &e/ec &7— 54-slot ender chest",
                    "&8┃ &e/pv &7— 3 personal vaults",
                    "&8┃ &e/fix &7— 1 free repair / day",
                    "",
                    "&aFeatures",
                    "&8┃ &7MobCoins &a1.25x",
                    "&8┃ &7Paid /fix: &a$450"));
        }

        inv.setItem(21, rankItem(Material.GOLD_CHESTPLATE, 1, tier,
                "&d&lVANGUARD",
                "&7Includes Warrior.",
                "",
                "&eCommands",
                "&8┃ &e/kit &7— Vanguard kits",
                "&8┃ &e/nick &7— set a nickname",
                "&8┃ &e/reclaim &7— map starter keys",
                "&8┃ &e/ec &7— 54-slot  &8·  &e/pv &7— 4 vaults",
                "&8┃ &e/fix &7— 2 free repairs / day",
                "",
                "&aFeatures",
                "&8┃ &7Shop discount &a3%",
                "&8┃ &7MobCoins &a1.5x",
                "&8┃ &7Paid /fix: &a$400"));

        inv.setItem(23, rankItem(Material.EMERALD, 2, tier,
                "&a&lSERPENT",
                "&7Includes Vanguard.",
                "",
                "&eCommands",
                "&8┃ &e/kit &7— Serpent kits",
                "&8┃ &e/nick &7· &e/reclaim",
                "&8┃ &e/ec &7— 54-slot  &8·  &e/pv &7— 5 vaults",
                "&8┃ &e/fix &7— 4 free repairs / day",
                "",
                "&aFeatures",
                "&8┃ &7Colored chat &8· &e/chatcolor",
                "&8┃ &7Name color &8· &e/rankcolor",
                "&8┃ &7Shop discount &a6%",
                "&8┃ &7MobCoins &a2x",
                "&8┃ &7Paid /fix: &a$350"));

        inv.setItem(25, rankItem(Material.NETHER_STAR, 3, tier,
                "&6&lAPEX",
                "&7Includes Serpent.",
                "",
                "&eCommands",
                "&8┃ &e/kit &7— APEX kits",
                "&8┃ &e/nick &7· &e/reclaim",
                "&8┃ &e/ec &7— 54-slot  &8·  &e/pv &7— 6 vaults",
                "&8┃ &e/fix &7— 6 free repairs / day",
                "",
                "&aFeatures",
                "&8┃ &7Colored chat &8· &e/chatcolor",
                "&8┃ &7Name color &8· &e/rankcolor",
                "&8┃ &7Shop discount &a10%",
                "&8┃ &7Kill gold &a+25%",
                "&8┃ &7MobCoins &a2x",
                "&8┃ &7Paid /fix: &a$300  &8·  &7No PV cooldown"));

        inv.setItem(31, new ItemBuilder(Material.BOOK)
                .setName("&f&lHow kits work")
                .setLore(
                        "&8┃ &e/kit &7— claim your rank loadouts",
                        "&8┃ &7Always-on is diamond P3. Daily restocks. Weekly pieces build a set.",
                        "&8┃ &7Sets and crates still go higher than kits.",
                        "",
                        "&8┃ &e/reclaim &7— Warrior+ once per rank / map")
                .build());

        inv.setItem(SLOT_STORE, new ItemBuilder(Material.GOLD_INGOT)
                .setName("&6&lStore")
                .setLore(
                        "&7Ranks, keys, and more.",
                        "",
                        "&8┃ &fstore.theapex.gg",
                        "&8┃ &e/store",
                        "",
                        "&8▸ &7Click to open the link")
                .addGlow()
                .build());

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CLICK, 0.4f, 1.2f);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        if (!(e.getView().getTopInventory().getHolder() instanceof RanksMenuHolder
                || GUI_MENU_TITLE.equals(e.getView().getTitle()))) {
            return;
        }
        e.setCancelled(true);
        Player player = (Player) e.getWhoClicked();
        if (e.getCurrentItem() == null || e.getCurrentItem().getType() == Material.AIR) return;

        player.playSound(player.getLocation(), Sound.CLICK, 0.4f, 1.25f);
        if (e.getSlot() == SLOT_STORE) {
            player.closeInventory();
            player.performCommand("store");
        }
    }

    private ItemStack buildYourCard(Player player, int tier) {
        String rankName;
        if (tier == 3) rankName = "&6APEX";
        else if (tier == 2) rankName = "&aSerpent";
        else if (tier == 1) rankName = "&dVanguard";
        else if (tier == 0) rankName = "&bWarrior";
        else rankName = "&7None";

        int vaults = plugin.getVaultManager() != null
                ? plugin.getVaultManager().getTotalUnlockedVaults(player) : 1;
        int discount = plugin.getShopManager() != null
                ? plugin.getShopManager().getDiscountPercent(player) : 0;
        int freeFix = plugin.getRepairManager() != null
                ? plugin.getRepairManager().getMaxFreeRepairs(player) : 0;
        int remainingFix = plugin.getRepairManager() != null
                ? plugin.getRepairManager().getRemainingFreeRepairs(player) : 0;
        String mobLabel = plugin.getMobCoinManager() != null
                ? plugin.getMobCoinManager().getRankMultiplierLabel(player) : null;
        double mobMult = plugin.getMobCoinManager() != null
                ? plugin.getMobCoinManager().getRankMultiplier(player) : 1.0;

        ItemBuilder card = new ItemBuilder(Material.SKULL_ITEM, 1, (short) 3)
                .setSkullOwner(player.getName())
                .setName("&f&l" + player.getName())
                .setLore(
                        "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                        "&8┃ &7Rank: " + rankName,
                        "&8┃ &7Vaults: &f" + vaults,
                        "&8┃ &7Shop off: &a" + discount + "%",
                        "&8┃ &7Free /fix: &f" + remainingFix + "&7/&f" + freeFix + " &7today",
                        "&8┃ &7MobCoins: &e" + (mobLabel != null ? mobLabel + " " : "") + mobMult + "x",
                        "",
                        "&eYour commands",
                        "&8┃ &e/kit &7· &e/ec &7· &e/pv &7· &e/fix",
                        commandLine(player),
                        "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                        "&7This card updates each time you open /ranks.");
        return card.build();
    }

    private String commandLine(Player player) {
        StringBuilder extra = new StringBuilder("&8┃ ");
        boolean any = false;
        if (hasNick(player)) {
            extra.append("&e/nick");
            any = true;
        }
        if (hasReclaim(player)) {
            if (any) extra.append(" &7· ");
            extra.append("&e/reclaim");
            any = true;
        }
        if (player.hasPermission("apex.mechanic.fly")) {
            if (any) extra.append(" &7· ");
            extra.append("&7spawn fly");
            any = true;
        }
        if (hasChatColor(player)) {
            if (any) extra.append(" &7· ");
            extra.append("&e/chatcolor");
            any = true;
        }
        if (hasRankColor(player)) {
            if (any) extra.append(" &7· ");
            extra.append("&e/rankcolor");
            any = true;
        }
        if (!any) extra.append("&7No extra rank commands");
        return extra.toString();
    }

    private ItemStack rankItem(Material mat, int itemTier, int playerTier, String name, String... lore) {
        boolean owned = playerTier >= itemTier;
        String[] withStatus = new String[lore.length + 3];
        withStatus[0] = owned ? "&aYou have this rank." : "&7You do not have this rank.";
        withStatus[1] = "";
        System.arraycopy(lore, 0, withStatus, 2, lore.length);
        withStatus[withStatus.length - 1] = owned ? "&8▸ &aOwned" : "&8▸ &7Buy at store.theapex.gg";
        ItemBuilder b = new ItemBuilder(mat).setName(name).setLore(withStatus);
        if (owned) b.addGlow();
        return b.build();
    }

    private static int getRankTier(Player p) {
        if (p.hasPermission("apex.rank.apex")) return 3;
        if (p.hasPermission("apex.rank.serpent")) return 2;
        if (p.hasPermission("apex.rank.vanguard")) return 1;
        if (p.hasPermission("apex.rank.warrior")) return 0;
        return -1;
    }

    private static boolean hasNick(Player player) {
        return player.hasPermission("apex.rank.vanguard")
                || player.hasPermission("apex.rank.serpent")
                || player.hasPermission("apex.rank.apex");
    }

    private static boolean hasReclaim(Player player) {
        return player.hasPermission("apex.rank.warrior")
                || player.hasPermission("apex.rank.vanguard")
                || player.hasPermission("apex.rank.serpent")
                || player.hasPermission("apex.rank.apex");
    }

    private static boolean hasChatColor(Player player) {
        return player.hasPermission("apex.rank.serpent")
                || player.hasPermission("apex.rank.apex")
                || player.hasPermission("apex.chatcolor");
    }

    private static boolean hasRankColor(Player player) {
        return player.hasPermission("apex.rank.serpent")
                || player.hasPermission("apex.rank.apex")
                || player.hasPermission("apex.rankcolor");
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
        return new ItemBuilder(Material.STAINED_GLASS_PANE, 1, data).setName(" ").build();
    }
}
