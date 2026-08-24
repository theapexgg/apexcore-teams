package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.commands.GiveItemCommand;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.managers.ApexPassManager;
import gg.theapex.core.managers.CrateManager;
import gg.theapex.core.pass.BattlePassRewardTable;
import gg.theapex.core.pets.PetType;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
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
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Live admin editor for {@code battlepass_rewards.yml}.
 * Open with {@code /pass editor} or Apex Manage.
 */
public final class BattlePassEditorGUI implements Listener {

    private static final int TIERS_PER_PAGE = 9;
    private static final int[] COMMAND_SLOTS = {
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34
    };
    private static final int[] PICKER_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34
    };
    private static final Material[] ICON_PALETTE = {
            Material.GOLD_NUGGET, Material.GOLD_INGOT, Material.GOLD_BLOCK,
            Material.EXP_BOTTLE, Material.INK_SACK, Material.WEB,
            Material.TRIPWIRE_HOOK, Material.EMERALD, Material.EMERALD_BLOCK,
            Material.NETHER_STAR, Material.CHEST, Material.ENDER_CHEST,
            Material.BOOK, Material.PAPER, Material.POTION,
            Material.DIAMOND, Material.DIAMOND_CHESTPLATE, Material.SKULL_ITEM,
            Material.NAME_TAG, Material.HOPPER, Material.BEACON
    };
    private static final String[] GIVEITEM_PRESETS = {
            "xpbottle_5k", "combatweb", "rarecombatweb",
            "book_common", "book_rare", "book_legendary",
            "rename", "stattrak", "vault_unlocker",
            "kill_money_booster", "money_pouch_small",
            "pot_strength2_burst", "pot_hyper", "pot_strength3",
            "setp4u3_immortal_random", "setp4u3_oblivion_random",
            "setp4u3_blackbeard_random", "setp4u3_aether_random",
            "voucher_apex_weekly", "voucher_special_kit", "voucher_serpent_weekly"
    };
    private static final Pattern TRAILING_INT = Pattern.compile("^(.*\\s)(\\d+)$");

    private final ApexCore plugin;
    private final Map<UUID, ChatPrompt> awaiting = new HashMap<UUID, ChatPrompt>();

    public BattlePassEditorGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void openTrack(Player player) {
        openTrack(player, 1, false);
    }

    public void openTrack(Player player, int focusLevel, boolean fromManage) {
        openTrackPage(player, pageForLevel(focusLevel), fromManage);
    }

    public void openTrackPage(Player player, int page, boolean fromManage) {
        ApexPassManager pass = plugin.getApexPassManager();
        if (pass == null) {
            player.sendMessage(ApexTheme.prefix("&cBattle pass is not loaded."));
            return;
        }
        int max = maxPage();
        if (page < 1) page = 1;
        if (page > max) page = max;

        TrackHolder holder = new TrackHolder(page, fromManage);
        Inventory inv = Bukkit.createInventory(holder, 54, color("&8» &6&lPASS EDITOR &8«"));
        fillDark(inv);

        int start = (page - 1) * TIERS_PER_PAGE + 1;
        inv.setItem(4, item(Material.NETHER_STAR, "&6&lBattle Pass Editor",
                "&7Live file: &fbattlepass_rewards.yml",
                "&7Tiers &f1&7–&f" + BattlePassRewardTable.MAX_LEVEL,
                "&7This page: &e" + start + " &7– &e"
                        + Math.min(start + TIERS_PER_PAGE - 1, BattlePassRewardTable.MAX_LEVEL),
                "",
                "&7Click a reward to edit it.",
                "&7Changes save immediately."));

        for (int i = 0; i < TIERS_PER_PAGE; i++) {
            int level = start + i;
            if (level > BattlePassRewardTable.MAX_LEVEL) {
                inv.setItem(9 + i, pane((short) 15));
                inv.setItem(18 + i, pane((short) 15));
                inv.setItem(27 + i, pane((short) 15));
                continue;
            }
            holder.freeAt.put(Integer.valueOf(9 + i), Integer.valueOf(level));
            holder.premiumAt.put(Integer.valueOf(27 + i), Integer.valueOf(level));
            inv.setItem(9 + i, trackReward(pass, level, false));
            inv.setItem(18 + i, tierMarker(level));
            inv.setItem(27 + i, trackReward(pass, level, true));
        }

        if (page > 1) {
            inv.setItem(45, item(Material.ARROW, "&e« Previous", "&7Page &f" + (page - 1)));
        }
        inv.setItem(46, item(Material.COMPASS, "&e&lJump to tier",
                "&7Type a level in chat.",
                "&eClick &7→ jump"));
        inv.setItem(47, item(Material.HOPPER, "&e&lReload YAML",
                "&7Re-read battlepass_rewards.yml",
                "&7from disk.",
                "",
                "&eClick to reload"));
        inv.setItem(49, item(Material.BOOK, "&6Page &f" + page + "&7/&f" + max,
                "&7Free row on top, APEX+ below."));
        if (fromManage) {
            inv.setItem(48, item(Material.ARROW, "&c« Apex Manage", "&7Return to config hub"));
        }
        if (page < max) {
            inv.setItem(53, item(Material.ARROW, "&eNext »", "&7Page &f" + (page + 1)));
        }

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.6f, 1.15f);
    }

    public void openEdit(Player player, int level, boolean premium, int page, boolean fromManage) {
        ApexPassManager pass = plugin.getApexPassManager();
        if (pass == null) return;
        level = clampLevel(level);

        EditHolder holder = new EditHolder(level, premium, page, fromManage);
        Inventory inv = Bukkit.createInventory(holder, 54, color("&8» &6&lPASS TIER &8«"));
        fillDark(inv);

        String track = premium ? "&6APEX+" : "&7Free";
        String name = pass.getRewardNameRaw(level, premium);
        Material icon = pass.getRewardIcon(level, premium);
        List<String> cmds = pass.getRewardCommands(level, premium);

        inv.setItem(4, item(Material.NETHER_STAR, "&6&lTier " + level + " " + track,
                "&7Name: " + name,
                "&7Icon: &f" + (icon == null ? "CHEST" : icon.name()),
                "&7Commands: &f" + cmds.size(),
                "",
                "&7Auto-saves to YAML."));
        inv.setItem(11, iconButton(icon, name));
        inv.setItem(13, item(Material.NAME_TAG, "&e&lReward Name",
                "&7Current: " + name,
                "",
                "&eClick &7→ type in chat"));
        inv.setItem(15, item(premium ? Material.GOLD_INGOT : Material.IRON_INGOT,
                premium ? "&6&lAPEX+ Track" : "&7&lFree Track",
                "&7Editing the " + (premium ? "&6premium" : "&7free") + " &7payout."));

        for (int i = 0; i < COMMAND_SLOTS.length; i++) {
            int slot = COMMAND_SLOTS[i];
            if (i < cmds.size()) {
                holder.commandAt.put(Integer.valueOf(slot), Integer.valueOf(i));
                inv.setItem(slot, commandItem(cmds.get(i), i));
            } else {
                inv.setItem(slot, pane((short) 7));
            }
        }

        inv.setItem(37, item(Material.HOPPER, "&a&lAdd Command",
                "&7Cash, MobCoins, crate key,",
                "&7giveitem, pet, or custom.",
                "",
                "&eClick to add"));
        inv.setItem(39, item(Material.EMERALD, "&a&lTest Give",
                "&7Runs this payout on you.",
                "&7Does &nnot&7 mark it claimed.",
                "",
                "&eClick to test"));
        inv.setItem(41, item(Material.TNT, "&c&lReset to Default",
                "&7Restore the S3 default",
                "&7for this tier + track.",
                "",
                "&cClick to reset"));
        inv.setItem(45, item(Material.ARROW, "&c« Back", "&7Return to the track"));
        player.openInventory(inv);
    }

    public void openAdd(Player player, int level, boolean premium, int page, boolean fromManage) {
        AddHolder holder = new AddHolder(level, premium, page, fromManage);
        Inventory inv = Bukkit.createInventory(holder, 45, color("&8» &a&lADD PAYOUT &8«"));
        fillDark(inv);
        inv.setItem(4, item(Material.HOPPER, "&a&lAdd a payout",
                "&7Tier &e" + level + " " + (premium ? "&6APEX+" : "&7Free")));
        inv.setItem(19, item(Material.GOLD_INGOT, "&a&lCash",
                "&7eco give %player% <amount>",
                "",
                "&eClick &7→ type amount"));
        inv.setItem(20, item(Material.INK_SACK, "&6&lMobCoins",
                "&7mobcoins give %player% <amount>",
                "",
                "&eClick &7→ type amount"));
        inv.setItem(21, item(Material.TRIPWIRE_HOOK, "&e&lCrate Key",
                "&7Pick a crate from the list."));
        inv.setItem(22, item(Material.CHEST, "&b&lGiveitem",
                "&7Presets used on the pass,",
                "&7or type a custom id."));
        inv.setItem(23, item(Material.SKULL_ITEM, "&d&lPet",
                "&7pet give %player% <type> 1"));
        inv.setItem(24, item(Material.PAPER, "&f&lCustom command",
                "&7Any console command.",
                "&7Use %player% for the claimer."));
        inv.setItem(36, item(Material.ARROW, "&c« Back", "&7Return to the tier"));
        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CLICK, 1f, 1.2f);
    }

    public void openCrates(Player player, int level, boolean premium, int page, boolean fromManage, int cratePage) {
        CrateManager crates = plugin.getCrateManager();
        List<Crate> list = new ArrayList<Crate>();
        if (crates != null) list.addAll(crates.getCrates());
        Collections.sort(list, new Comparator<Crate>() {
            @Override
            public int compare(Crate a, Crate b) {
                return a.getId().compareToIgnoreCase(b.getId());
            }
        });

        int per = PICKER_SLOTS.length;
        int total = Math.max(1, (int) Math.ceil(list.size() / (double) per));
        if (cratePage < 1) cratePage = 1;
        if (cratePage > total) cratePage = total;

        CrateHolder holder = new CrateHolder(level, premium, page, fromManage, cratePage);
        Inventory inv = Bukkit.createInventory(holder, 54, color("&8» &e&lPICK CRATE &8«"));
        fillDark(inv);
        inv.setItem(4, item(Material.TRIPWIRE_HOOK, "&e&lCrate keys",
                "&7Click a crate to add &fx1",
                "&7Page &f" + cratePage + "&7/&f" + total));

        int start = (cratePage - 1) * per;
        for (int i = 0; i < per && start + i < list.size(); i++) {
            Crate crate = list.get(start + i);
            int slot = PICKER_SLOTS[i];
            holder.crateAt.put(Integer.valueOf(slot), crate.getId());
            ItemStack icon = crate.getKeyItem() != null
                    ? crate.getKeyItem().clone()
                    : item(Material.TRIPWIRE_HOOK, "&e" + crate.getId());
            ItemMeta meta = icon.getItemMeta();
            if (meta != null) {
                meta.setDisplayName(color("&e" + crate.getDisplayName()));
                List<String> lore = new ArrayList<String>();
                lore.add(color("&7Id: &f" + crate.getId()));
                lore.add("");
                lore.add(color("&eClick &7to add x1 key"));
                meta.setLore(lore);
                icon.setItemMeta(meta);
            }
            inv.setItem(slot, icon);
        }
        if (cratePage > 1) inv.setItem(45, item(Material.ARROW, "&e« Previous"));
        if (cratePage < total) inv.setItem(53, item(Material.ARROW, "&eNext »"));
        inv.setItem(49, item(Material.ARROW, "&c« Back", "&7Return to add menu"));
        player.openInventory(inv);
    }

    public void openGiveItems(Player player, int level, boolean premium, int page, boolean fromManage) {
        ItemHolder holder = new ItemHolder(level, premium, page, fromManage);
        Inventory inv = Bukkit.createInventory(holder, 54, color("&8» &b&lGIVEITEM &8«"));
        fillDark(inv);
        inv.setItem(4, item(Material.CHEST, "&b&lPass giveitems",
                "&7Click to add &fgiveitem <id> %player%"));
        GiveItemCommand give = plugin.getGiveItemCommand();
        for (int i = 0; i < GIVEITEM_PRESETS.length && i < PICKER_SLOTS.length; i++) {
            String id = GIVEITEM_PRESETS[i];
            int slot = PICKER_SLOTS[i];
            holder.itemAt.put(Integer.valueOf(slot), id);
            ItemStack icon = give != null ? give.resolvePreviewItem(id) : null;
            if (icon == null) icon = item(Material.CHEST, "&b" + id);
            ItemMeta meta = icon.getItemMeta();
            if (meta != null) {
                meta.setDisplayName(color("&b" + id));
                List<String> lore = meta.hasLore() ? new ArrayList<String>(meta.getLore()) : new ArrayList<String>();
                lore.add("");
                lore.add(color("&eClick &7to add this giveitem"));
                meta.setLore(lore);
                icon.setItemMeta(meta);
            }
            inv.setItem(slot, icon);
        }
        inv.setItem(40, item(Material.BOOK, "&e&lType item id",
                "&7For ids not on this page.",
                "&eClick &7→ type in chat"));
        inv.setItem(45, item(Material.ARROW, "&c« Back", "&7Return to add menu"));
        player.openInventory(inv);
    }

    public void openPets(Player player, int level, boolean premium, int page, boolean fromManage) {
        PetHolder holder = new PetHolder(level, premium, page, fromManage);
        Inventory inv = Bukkit.createInventory(holder, 45, color("&8» &d&lPET &8«"));
        fillDark(inv);
        inv.setItem(4, item(Material.SKULL_ITEM, "&d&lPass pets",
                "&7Adds &fpet give %player% <type> 1"));
        PetType[] types = PetType.values();
        int[] slots = {20, 21, 22, 23};
        for (int i = 0; i < types.length && i < slots.length; i++) {
            PetType type = types[i];
            holder.petAt.put(Integer.valueOf(slots[i]), type);
            inv.setItem(slots[i], item(Material.SKULL_ITEM, "&d&l" + type.name(),
                    "&7Command: &fpet give %player% " + type.name().toLowerCase(Locale.ROOT) + " 1",
                    "",
                    "&eClick to add"));
        }
        inv.setItem(36, item(Material.ARROW, "&c« Back", "&7Return to add menu"));
        player.openInventory(inv);
    }

    public void openIcons(Player player, int level, boolean premium, int page, boolean fromManage) {
        IconHolder holder = new IconHolder(level, premium, page, fromManage);
        Inventory inv = Bukkit.createInventory(holder, 54, color("&8» &e&lICON &8«"));
        fillDark(inv);
        inv.setItem(4, item(Material.CHEST, "&e&lReward icon",
                "&7Click a material, or go back",
                "&7and drop an item on the icon slot."));
        for (int i = 0; i < ICON_PALETTE.length && i < PICKER_SLOTS.length; i++) {
            Material mat = ICON_PALETTE[i];
            int slot = PICKER_SLOTS[i];
            holder.iconAt.put(Integer.valueOf(slot), mat);
            inv.setItem(slot, item(mat, "&e" + mat.name(), "&eClick to use"));
        }
        inv.setItem(45, item(Material.ARROW, "&c« Back", "&7Return to the tier"));
        player.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        InventoryHolder raw = e.getInventory().getHolder();
        if (!isOurs(raw)) return;

        Player player = (Player) e.getWhoClicked();
        if (!player.hasPermission("apex.admin")) {
            e.setCancelled(true);
            player.closeInventory();
            return;
        }

        boolean top = e.getClickedInventory() != null && e.getClickedInventory().equals(e.getView().getTopInventory());
        if (!top) {
            if (e.getClick() == ClickType.SHIFT_LEFT || e.getClick() == ClickType.SHIFT_RIGHT) {
                e.setCancelled(true);
            }
            return;
        }
        e.setCancelled(true);

        int slot = e.getRawSlot();
        ClickType click = e.getClick();
        if (raw instanceof TrackHolder) {
            handleTrack(player, (TrackHolder) raw, slot);
        } else if (raw instanceof EditHolder) {
            handleEdit(player, (EditHolder) raw, slot, click, e.getCursor());
        } else if (raw instanceof AddHolder) {
            handleAdd(player, (AddHolder) raw, slot);
        } else if (raw instanceof CrateHolder) {
            handleCrates(player, (CrateHolder) raw, slot);
        } else if (raw instanceof ItemHolder) {
            handleItems(player, (ItemHolder) raw, slot);
        } else if (raw instanceof PetHolder) {
            handlePets(player, (PetHolder) raw, slot);
        } else if (raw instanceof IconHolder) {
            handleIcons(player, (IconHolder) raw, slot);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (isOurs(e.getInventory().getHolder())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onChat(AsyncPlayerChatEvent e) {
        final ChatPrompt prompt = awaiting.get(e.getPlayer().getUniqueId());
        if (prompt == null) return;
        e.setCancelled(true);
        awaiting.remove(e.getPlayer().getUniqueId());
        final Player player = e.getPlayer();
        final String input = e.getMessage().trim();
        Bukkit.getScheduler().runTask(plugin, new Runnable() {
            @Override
            public void run() {
                applyChat(player, prompt, input);
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        awaiting.remove(e.getPlayer().getUniqueId());
    }

    private void handleTrack(Player player, TrackHolder holder, int slot) {
        if (slot == 45 && holder.page > 1) {
            openTrackPage(player, holder.page - 1, holder.fromManage);
            return;
        }
        if (slot == 53 && holder.page < maxPage()) {
            openTrackPage(player, holder.page + 1, holder.fromManage);
            return;
        }
        if (slot == 46) {
            beginChat(player, ChatMode.JUMP, 1, false, holder.page, holder.fromManage, -1,
                    "&7Type a tier &f1&7–&f" + BattlePassRewardTable.MAX_LEVEL,
                    "&7or &fcancel");
            return;
        }
        if (slot == 47) {
            plugin.getApexPassManager().loadRewardsConfig();
            player.sendMessage(ApexTheme.prefix("&aReloaded &fbattlepass_rewards.yml&a."));
            player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1.4f);
            openTrackPage(player, holder.page, holder.fromManage);
            return;
        }
        if (slot == 48 && holder.fromManage && plugin.getApexManageGUI() != null) {
            plugin.getApexManageGUI().openMain(player);
            return;
        }
        Integer free = holder.freeAt.get(Integer.valueOf(slot));
        if (free != null) {
            openEdit(player, free.intValue(), false, holder.page, holder.fromManage);
            return;
        }
        Integer prem = holder.premiumAt.get(Integer.valueOf(slot));
        if (prem != null) {
            openEdit(player, prem.intValue(), true, holder.page, holder.fromManage);
        }
    }

    private void handleEdit(Player player, EditHolder holder, int slot, ClickType click, ItemStack cursor) {
        ApexPassManager pass = plugin.getApexPassManager();
        if (slot == 45) {
            openTrackPage(player, holder.page, holder.fromManage);
            return;
        }
        if (slot == 11) {
            if (cursor != null && cursor.getType() != Material.AIR) {
                if (pass.setRewardIcon(holder.level, holder.premium, cursor.getType())) {
                    ping(player, "&aIcon set to &f" + cursor.getType().name());
                    openEdit(player, holder.level, holder.premium, holder.page, holder.fromManage);
                    return;
                }
            }
            openIcons(player, holder.level, holder.premium, holder.page, holder.fromManage);
            return;
        }
        if (slot == 13) {
            beginChat(player, ChatMode.NAME, holder.level, holder.premium, holder.page, holder.fromManage, -1,
                    "&7Type the new reward name (use & codes).",
                    "&7Current: " + pass.getRewardNameRaw(holder.level, holder.premium),
                    "&7or &fcancel");
            return;
        }
        if (slot == 37) {
            openAdd(player, holder.level, holder.premium, holder.page, holder.fromManage);
            return;
        }
        if (slot == 39) {
            boolean ok = pass.testGiveReward(player, holder.level, holder.premium);
            player.sendMessage(ApexTheme.prefix(ok
                    ? "&aTest payout ran for tier &e" + holder.level + "&a."
                    : "&eTest payout finished with errors — check chat."));
            player.playSound(player.getLocation(), ok ? Sound.LEVEL_UP : Sound.VILLAGER_NO, 1f, 1.2f);
            return;
        }
        if (slot == 41) {
            if (pass.resetRewardToDefault(holder.level, holder.premium)) {
                ping(player, "&cReset tier &e" + holder.level + " &cto the S3 default.");
            }
            openEdit(player, holder.level, holder.premium, holder.page, holder.fromManage);
            return;
        }

        Integer index = holder.commandAt.get(Integer.valueOf(slot));
        if (index == null) return;
        List<String> cmds = pass.getRewardCommands(holder.level, holder.premium);
        if (index.intValue() < 0 || index.intValue() >= cmds.size()) return;
        String cmd = cmds.get(index.intValue());

        if (click == ClickType.DROP || click == ClickType.CONTROL_DROP) {
            pass.removeRewardCommand(holder.level, holder.premium, index.intValue());
            player.playSound(player.getLocation(), Sound.ITEM_BREAK, 0.7f, 1.2f);
            openEdit(player, holder.level, holder.premium, holder.page, holder.fromManage);
            return;
        }
        if (click == ClickType.SHIFT_LEFT) {
            pass.moveRewardCommand(holder.level, holder.premium, index.intValue(), -1);
            openEdit(player, holder.level, holder.premium, holder.page, holder.fromManage);
            return;
        }
        if (click == ClickType.SHIFT_RIGHT) {
            pass.moveRewardCommand(holder.level, holder.premium, index.intValue(), 1);
            openEdit(player, holder.level, holder.premium, holder.page, holder.fromManage);
            return;
        }

        Integer bump = amountDelta(cmd, click);
        if (bump != null) {
            String next = withAmount(cmd, bump.intValue());
            if (next != null) {
                pass.replaceRewardCommand(holder.level, holder.premium, index.intValue(), next);
                player.playSound(player.getLocation(), Sound.CLICK, 1f, 1.3f);
                openEdit(player, holder.level, holder.premium, holder.page, holder.fromManage);
                return;
            }
        }

        beginChat(player, ChatMode.EDIT_COMMAND, holder.level, holder.premium, holder.page, holder.fromManage, index.intValue(),
                "&7Type the new command. Use %player%.",
                "&7Current: &f" + cmd,
                "&7or &fcancel");
    }

    private void handleAdd(Player player, AddHolder holder, int slot) {
        if (slot == 36) {
            openEdit(player, holder.level, holder.premium, holder.page, holder.fromManage);
            return;
        }
        if (slot == 19) {
            beginChat(player, ChatMode.ECO_AMOUNT, holder.level, holder.premium, holder.page, holder.fromManage, -1,
                    "&7Type the cash amount (whole dollars).",
                    "&7or &fcancel");
            return;
        }
        if (slot == 20) {
            beginChat(player, ChatMode.MOBCOIN_AMOUNT, holder.level, holder.premium, holder.page, holder.fromManage, -1,
                    "&7Type the MobCoin amount.",
                    "&7or &fcancel");
            return;
        }
        if (slot == 21) {
            openCrates(player, holder.level, holder.premium, holder.page, holder.fromManage, 1);
            return;
        }
        if (slot == 22) {
            openGiveItems(player, holder.level, holder.premium, holder.page, holder.fromManage);
            return;
        }
        if (slot == 23) {
            openPets(player, holder.level, holder.premium, holder.page, holder.fromManage);
            return;
        }
        if (slot == 24) {
            beginChat(player, ChatMode.ADD_COMMAND, holder.level, holder.premium, holder.page, holder.fromManage, -1,
                    "&7Type a console command. Use %player%.",
                    "&7Example: &fgiveitem combatweb %player%",
                    "&7or &fcancel");
        }
    }

    private void handleCrates(Player player, CrateHolder holder, int slot) {
        if (slot == 45) {
            openCrates(player, holder.level, holder.premium, holder.page, holder.fromManage, holder.cratePage - 1);
            return;
        }
        if (slot == 53) {
            openCrates(player, holder.level, holder.premium, holder.page, holder.fromManage, holder.cratePage + 1);
            return;
        }
        if (slot == 49) {
            openAdd(player, holder.level, holder.premium, holder.page, holder.fromManage);
            return;
        }
        String id = holder.crateAt.get(Integer.valueOf(slot));
        if (id == null) return;
        addCmd(player, holder.level, holder.premium, holder.page, holder.fromManage,
                "crate key %player% " + id + " 1");
    }

    private void handleItems(Player player, ItemHolder holder, int slot) {
        if (slot == 45) {
            openAdd(player, holder.level, holder.premium, holder.page, holder.fromManage);
            return;
        }
        if (slot == 40) {
            beginChat(player, ChatMode.GIVEITEM_ID, holder.level, holder.premium, holder.page, holder.fromManage, -1,
                    "&7Type a giveitem id (e.g. &fcombatweb&7).",
                    "&7or &fcancel");
            return;
        }
        String id = holder.itemAt.get(Integer.valueOf(slot));
        if (id == null) return;
        addCmd(player, holder.level, holder.premium, holder.page, holder.fromManage,
                "giveitem " + id + " %player%");
    }

    private void handlePets(Player player, PetHolder holder, int slot) {
        if (slot == 36) {
            openAdd(player, holder.level, holder.premium, holder.page, holder.fromManage);
            return;
        }
        PetType type = holder.petAt.get(Integer.valueOf(slot));
        if (type == null) return;
        addCmd(player, holder.level, holder.premium, holder.page, holder.fromManage,
                "pet give %player% " + type.name().toLowerCase(Locale.ROOT) + " 1");
    }

    private void handleIcons(Player player, IconHolder holder, int slot) {
        if (slot == 45) {
            openEdit(player, holder.level, holder.premium, holder.page, holder.fromManage);
            return;
        }
        Material mat = holder.iconAt.get(Integer.valueOf(slot));
        if (mat == null) return;
        plugin.getApexPassManager().setRewardIcon(holder.level, holder.premium, mat);
        ping(player, "&aIcon set to &f" + mat.name());
        openEdit(player, holder.level, holder.premium, holder.page, holder.fromManage);
    }

    private void applyChat(Player player, ChatPrompt prompt, String input) {
        if (input.equalsIgnoreCase("cancel")) {
            player.sendMessage(ApexTheme.prefix("&7Cancelled."));
            reopenAfterChat(player, prompt);
            return;
        }
        ApexPassManager pass = plugin.getApexPassManager();
        switch (prompt.mode) {
            case JUMP:
                try {
                    openTrack(player, Integer.parseInt(input), prompt.fromManage);
                } catch (NumberFormatException ex) {
                    player.sendMessage(ApexTheme.prefix("&cNot a number."));
                    openTrackPage(player, prompt.page, prompt.fromManage);
                }
                return;
            case NAME:
                if (pass.setRewardName(prompt.level, prompt.premium, input)) {
                    ping(player, "&aName updated.");
                }
                break;
            case ADD_COMMAND:
                addCmd(player, prompt.level, prompt.premium, prompt.page, prompt.fromManage, input);
                return;
            case EDIT_COMMAND:
                if (pass.replaceRewardCommand(prompt.level, prompt.premium, prompt.commandIndex, input)) {
                    ping(player, "&aCommand updated.");
                }
                break;
            case ECO_AMOUNT:
                addCmd(player, prompt.level, prompt.premium, prompt.page, prompt.fromManage,
                        "eco give %player% " + parsePositiveInt(input, 50));
                return;
            case MOBCOIN_AMOUNT:
                addCmd(player, prompt.level, prompt.premium, prompt.page, prompt.fromManage,
                        "mobcoins give %player% " + parsePositiveInt(input, 10));
                return;
            case GIVEITEM_ID:
                addCmd(player, prompt.level, prompt.premium, prompt.page, prompt.fromManage,
                        "giveitem " + input.toLowerCase(Locale.ROOT).replace(" ", "_") + " %player%");
                return;
            default:
                break;
        }
        reopenAfterChat(player, prompt);
    }

    private void reopenAfterChat(Player player, ChatPrompt prompt) {
        if (prompt.mode == ChatMode.JUMP) {
            openTrackPage(player, prompt.page, prompt.fromManage);
        } else {
            openEdit(player, prompt.level, prompt.premium, prompt.page, prompt.fromManage);
        }
    }

    private void addCmd(Player player, int level, boolean premium, int page, boolean fromManage, String cmd) {
        if (!plugin.getApexPassManager().addRewardCommand(level, premium, cmd)) {
            player.sendMessage(ApexTheme.prefix("&cCould not add (max 14 commands, or empty)."));
            player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
        } else {
            ping(player, "&aAdded &f" + cmd);
        }
        openEdit(player, level, premium, page, fromManage);
    }

    private void beginChat(Player player, ChatMode mode, int level, boolean premium, int page,
                           boolean fromManage, int commandIndex, String... lines) {
        awaiting.put(player.getUniqueId(), new ChatPrompt(mode, level, premium, page, fromManage, commandIndex));
        player.closeInventory();
        player.sendMessage(ApexTheme.prefix("&6Pass Editor"));
        for (int i = 0; i < lines.length; i++) {
            player.sendMessage(ChatUtil.color(lines[i]));
        }
    }

    private ItemStack trackReward(ApexPassManager pass, int level, boolean premium) {
        Material icon = pass.getRewardIcon(level, premium);
        if (icon == null || icon == Material.AIR) icon = premium ? Material.GOLD_INGOT : Material.CHEST;
        String name = pass.getRewardNameRaw(level, premium);
        List<String> cmds = pass.getRewardCommands(level, premium);
        List<String> lore = new ArrayList<String>();
        lore.add("&8----------------");
        lore.add(premium ? "&6APEX+ &7track" : "&7Free track");
        lore.add("&7" + name);
        lore.add("");
        int shown = Math.min(cmds.size(), 4);
        for (int i = 0; i < shown; i++) lore.add("&8> &f" + cmds.get(i));
        if (cmds.size() > shown) lore.add("&8+" + (cmds.size() - shown) + " more");
        lore.add("");
        lore.add("&eClick to edit");
        return item(icon, (premium ? "&6" : "&e") + "Tier " + level, lore.toArray(new String[0]));
    }

    private ItemStack tierMarker(int level) {
        short data = (short) (level % 10 == 0 ? 1 : (level % 5 == 0 ? 4 : 7));
        return paneNamed(data, "&eTier " + level, "&7Milestone marker");
    }

    private ItemStack iconButton(Material icon, String name) {
        if (icon == null || icon == Material.AIR) icon = Material.CHEST;
        return item(icon, "&e&lIcon",
                "&7Shows on /pass for players.",
                "&7Current: &f" + icon.name(),
                "&7Name preview: " + name,
                "",
                "&eClick &7→ palette",
                "&eDrop an item here",
                "&7to use that material.");
    }

    private ItemStack commandItem(String cmd, int index) {
        List<String> lore = new ArrayList<String>();
        lore.add("&8#" + (index + 1));
        lore.add("&f" + cmd);
        lore.add("");
        if (hasAmount(cmd)) {
            lore.add("&eLeft/Right &7amount ±1");
            lore.add("&eShift-click &7±10");
        }
        lore.add("&eClick &7→ type a new command");
        lore.add("&eShift L/R &7move up/down");
        lore.add("&eQ &7remove");
        return item(commandIcon(cmd), "&ePayout " + (index + 1), lore.toArray(new String[0]));
    }

    private static Material commandIcon(String cmd) {
        String c = cmd.toLowerCase(Locale.ROOT);
        if (c.startsWith("eco ")) return Material.GOLD_INGOT;
        if (c.startsWith("mobcoins ")) return Material.INK_SACK;
        if (c.startsWith("crate ")) return Material.TRIPWIRE_HOOK;
        if (c.startsWith("giveitem ")) return Material.CHEST;
        if (c.startsWith("pet ")) return Material.SKULL_ITEM;
        return Material.PAPER;
    }

    private static Integer amountDelta(String cmd, ClickType click) {
        if (!hasAmount(cmd)) return null;
        if (click == ClickType.LEFT) return Integer.valueOf(1);
        if (click == ClickType.RIGHT) return Integer.valueOf(-1);
        if (click == ClickType.SHIFT_LEFT) return Integer.valueOf(10);
        if (click == ClickType.SHIFT_RIGHT) return Integer.valueOf(-10);
        return null;
    }

    private static boolean hasAmount(String cmd) {
        String c = cmd.toLowerCase(Locale.ROOT);
        return c.startsWith("eco give ") || c.startsWith("mobcoins give ") || c.startsWith("crate key ");
    }

    private static String withAmount(String cmd, int delta) {
        Matcher m = TRAILING_INT.matcher(cmd.trim());
        if (!m.matches()) return null;
        int amount = Integer.parseInt(m.group(2)) + delta;
        if (amount < 1) amount = 1;
        return m.group(1) + amount;
    }

    private static int parsePositiveInt(String input, int fallback) {
        try {
            return Math.max(1, Integer.parseInt(input.replace(",", "").trim()));
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static int pageForLevel(int level) {
        return ((clampLevel(level) - 1) / TIERS_PER_PAGE) + 1;
    }

    private static int clampLevel(int level) {
        if (level < 1) return 1;
        if (level > BattlePassRewardTable.MAX_LEVEL) return BattlePassRewardTable.MAX_LEVEL;
        return level;
    }

    private static int maxPage() {
        return (BattlePassRewardTable.MAX_LEVEL + TIERS_PER_PAGE - 1) / TIERS_PER_PAGE;
    }

    private void ping(Player player, String msg) {
        player.sendMessage(ApexTheme.prefix(msg));
        player.playSound(player.getLocation(), Sound.ORB_PICKUP, 1f, 1.4f);
    }

    private static boolean isOurs(InventoryHolder holder) {
        return holder instanceof TrackHolder
                || holder instanceof EditHolder
                || holder instanceof AddHolder
                || holder instanceof CrateHolder
                || holder instanceof ItemHolder
                || holder instanceof PetHolder
                || holder instanceof IconHolder;
    }

    private static void fillDark(Inventory inv) {
        ItemStack pane = pane((short) 15);
        for (int i = 0; i < inv.getSize(); i++) {
            if (inv.getItem(i) == null) inv.setItem(i, pane);
        }
    }

    private static ItemStack pane(short data) {
        return paneNamed(data, " ");
    }

    private static ItemStack paneNamed(short data, String name, String... lore) {
        ItemStack it = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta meta = it.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(color(name));
            if (lore != null && lore.length > 0) {
                List<String> lines = new ArrayList<String>();
                for (int i = 0; i < lore.length; i++) lines.add(color(lore[i]));
                meta.setLore(lines);
            }
            it.setItemMeta(meta);
        }
        return it;
    }

    private static ItemStack item(Material mat, String name, String... lore) {
        ItemStack it = new ItemStack(mat == null ? Material.CHEST : mat, 1);
        ItemMeta meta = it.getItemMeta();
        if (meta == null) return it;
        meta.setDisplayName(color(name));
        if (lore != null && lore.length > 0) {
            List<String> lines = new ArrayList<String>();
            for (int i = 0; i < lore.length; i++) lines.add(color(lore[i]));
            meta.setLore(lines);
        }
        it.setItemMeta(meta);
        return it;
    }

    private static String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    private enum ChatMode {
        NAME, ADD_COMMAND, EDIT_COMMAND, JUMP, ECO_AMOUNT, MOBCOIN_AMOUNT, GIVEITEM_ID
    }

    private static final class ChatPrompt {
        final ChatMode mode;
        final int level;
        final boolean premium;
        final int page;
        final boolean fromManage;
        final int commandIndex;

        ChatPrompt(ChatMode mode, int level, boolean premium, int page, boolean fromManage, int commandIndex) {
            this.mode = mode;
            this.level = level;
            this.premium = premium;
            this.page = page;
            this.fromManage = fromManage;
            this.commandIndex = commandIndex;
        }
    }

    public static final class TrackHolder implements InventoryHolder {
        final int page;
        final boolean fromManage;
        final Map<Integer, Integer> freeAt = new HashMap<Integer, Integer>();
        final Map<Integer, Integer> premiumAt = new HashMap<Integer, Integer>();
        TrackHolder(int page, boolean fromManage) {
            this.page = page;
            this.fromManage = fromManage;
        }
        @Override public Inventory getInventory() { return null; }
    }

    public static final class EditHolder implements InventoryHolder {
        final int level;
        final boolean premium;
        final int page;
        final boolean fromManage;
        final Map<Integer, Integer> commandAt = new HashMap<Integer, Integer>();
        EditHolder(int level, boolean premium, int page, boolean fromManage) {
            this.level = level;
            this.premium = premium;
            this.page = page;
            this.fromManage = fromManage;
        }
        @Override public Inventory getInventory() { return null; }
    }

    public static final class AddHolder implements InventoryHolder {
        final int level;
        final boolean premium;
        final int page;
        final boolean fromManage;
        AddHolder(int level, boolean premium, int page, boolean fromManage) {
            this.level = level;
            this.premium = premium;
            this.page = page;
            this.fromManage = fromManage;
        }
        @Override public Inventory getInventory() { return null; }
    }

    public static final class CrateHolder implements InventoryHolder {
        final int level;
        final boolean premium;
        final int page;
        final boolean fromManage;
        final int cratePage;
        final Map<Integer, String> crateAt = new HashMap<Integer, String>();
        CrateHolder(int level, boolean premium, int page, boolean fromManage, int cratePage) {
            this.level = level;
            this.premium = premium;
            this.page = page;
            this.fromManage = fromManage;
            this.cratePage = cratePage;
        }
        @Override public Inventory getInventory() { return null; }
    }

    public static final class ItemHolder implements InventoryHolder {
        final int level;
        final boolean premium;
        final int page;
        final boolean fromManage;
        final Map<Integer, String> itemAt = new HashMap<Integer, String>();
        ItemHolder(int level, boolean premium, int page, boolean fromManage) {
            this.level = level;
            this.premium = premium;
            this.page = page;
            this.fromManage = fromManage;
        }
        @Override public Inventory getInventory() { return null; }
    }

    public static final class PetHolder implements InventoryHolder {
        final int level;
        final boolean premium;
        final int page;
        final boolean fromManage;
        final Map<Integer, PetType> petAt = new HashMap<Integer, PetType>();
        PetHolder(int level, boolean premium, int page, boolean fromManage) {
            this.level = level;
            this.premium = premium;
            this.page = page;
            this.fromManage = fromManage;
        }
        @Override public Inventory getInventory() { return null; }
    }

    public static final class IconHolder implements InventoryHolder {
        final int level;
        final boolean premium;
        final int page;
        final boolean fromManage;
        final Map<Integer, Material> iconAt = new HashMap<Integer, Material>();
        IconHolder(int level, boolean premium, int page, boolean fromManage) {
            this.level = level;
            this.premium = premium;
            this.page = page;
            this.fromManage = fromManage;
        }
        @Override public Inventory getInventory() { return null; }
    }
}
