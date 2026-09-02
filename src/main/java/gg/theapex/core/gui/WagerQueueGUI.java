package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.managers.WagerManager;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.GuiTitles;
import gg.theapex.core.utils.ItemBuilder;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Captain picks 3–5 online members and a stake. Members ready from here too.
 */
public class WagerQueueGUI implements Listener {

    public static final String TITLE = GuiTitles.action("RANKED");

    private static final int SLOT_INFO = 4;
    private static final int SLOT_STAKE = 38;
    private static final int SLOT_QUEUE = 40;
    private static final int SLOT_LEAVE = 42;
    private static final int[] MEMBER_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25
    };

    private final ApexCore plugin;
    private final WagerManager wager;

    public WagerQueueGUI(ApexCore plugin, WagerManager wager) {
        this.plugin = plugin;
        this.wager = wager;
    }

    public void open(Player p) {
        Clan clan = plugin.getClanManager().getClanByPlayer(p);
        if (clan == null) {
            wager.msg(p, "&cJoin a team first.");
            return;
        }
        Holder holder = new Holder();
        Inventory inv = Bukkit.createInventory(holder, 54, TITLE);
        holder.inventory = inv;
        paint(p, clan, inv, holder);
        p.openInventory(inv);
    }

    public void refreshViewers(Clan clan) {
        if (clan == null) return;
        for (Player p : clan.getOnlineMembers()) {
            if (p.getOpenInventory() == null) continue;
            if (TITLE.equals(p.getOpenInventory().getTitle())) {
                open(p);
            }
        }
    }

    private void paint(Player p, Clan clan, Inventory inv, Holder holder) {
        ItemStack fill = new ItemBuilder(Material.STAINED_GLASS_PANE, 1, (short) 15).setName(" ").build();
        for (int i = 0; i < 54; i++) inv.setItem(i, fill);

        int place = wager.getRankedPlace(clan);
        String placeStr = place > 0 ? "#" + place : "-";
        inv.setItem(SLOT_INFO, new ItemBuilder(Material.NETHER_STAR)
                .setName("&6&lRanked")
                .setLore(
                        "&7Rating &8· &f" + clan.getWagerElo() + " &8(" + placeStr + ")",
                        "&7Record &8· &f" + clan.getWagerRecord(),
                        "&7Qualify &8· &f" + wager.getMinPoints() + " Team Points",
                        "&7Yours &8· &f" + (int) clan.getPoints() + " Pts",
                        "",
                        "&7Captain picks &f" + wager.getMinSize() + "&7-&f" + wager.getMaxSize()
                                + " &7fighters. Same size only."
                ).build());

        boolean captain = clan.isCaptain(p.getUniqueId());
        Player draftOwner = captain ? p : leaderOnline(clan);
        WagerManager.Draft draft = draftOwner != null
                ? wager.getOrCreateDraft(draftOwner, clan)
                : wager.getDraft(p.getUniqueId());
        WagerManager.QueueEntry queued = wager.getQueue(clan);

        List<Player> online = new ArrayList<Player>(clan.getOnlineMembers());
        int slotIdx = 0;
        for (Player member : online) {
            if (slotIdx >= MEMBER_SLOTS.length) break;
            int slot = MEMBER_SLOTS[slotIdx++];
            boolean selected = draft != null && draft.selected.contains(member.getUniqueId());
            boolean ready = queued != null && queued.ready.contains(member.getUniqueId());
            ItemBuilder skull = new ItemBuilder(Material.SKULL_ITEM, 1, (short) 3)
                    .setSkullOwner(member.getName())
                    .setName((selected ? "&a" : "&7") + member.getName());
            List<String> lore = new ArrayList<String>();
            if (clan.isLeader(member.getUniqueId())) lore.add("&6Leader");
            else if (clan.isCaptain(member.getUniqueId())) lore.add("&eCaptain");
            lore.add(selected ? "&aOn the slate" : "&7Sitting out");
            if (ready) lore.add("&aReady");
            if (captain && !member.getUniqueId().equals(p.getUniqueId())) {
                lore.add("");
                lore.add("&eClick to toggle");
            }
            inv.setItem(slot, skull.setLore(lore).setGlowing(selected).build());
            holder.slotToMember.put(Integer.valueOf(slot), member.getUniqueId());
        }

        int stake = draft == null ? wager.getDefaultStake() : draft.stake;
        int size = draft == null ? 1 : draft.selected.size();
        inv.setItem(SLOT_STAKE, new ItemBuilder(Material.GOLD_INGOT)
                .setName("&eStake &8· &f" + stake + " Pts")
                .setLore("&7Click to cycle.", "&7Must have the points on the board.")
                .build());

        if (queued != null) {
            inv.setItem(SLOT_QUEUE, new ItemBuilder(Material.EMERALD_BLOCK)
                    .setName("&aIn queue")
                    .setLore("&7" + queued.selected.size() + "v" + queued.selected.size(),
                            "&7Stake &8· &f" + queued.stake,
                            queued.isFullyReady() ? "&aAll ready" : "&eWaiting on ready")
                    .build());
            if (!captain && queued.selected.contains(p.getUniqueId()) && !queued.ready.contains(p.getUniqueId())) {
                inv.setItem(SLOT_QUEUE, new ItemBuilder(Material.EMERALD)
                        .setName("&a&lReady")
                        .setLore("&7Click to ready for this fight.")
                        .build());
            }
        } else if (captain) {
            inv.setItem(SLOT_QUEUE, new ItemBuilder(Material.WOOL, 1, (short) 5)
                    .setName("&a&lQueue " + size + "v" + size)
                    .setLore("&7Stake &8· &f" + stake + " Pts",
                            size < wager.getMinSize() || size > wager.getMaxSize()
                                    ? "&cPick " + wager.getMinSize() + " to " + wager.getMaxSize() + " fighters"
                                    : "&eClick to queue")
                    .build());
        } else {
            inv.setItem(SLOT_QUEUE, new ItemBuilder(Material.WOOL, 1, (short) 8)
                    .setName("&7Waiting on captain")
                    .setLore("&7Captains pick the slate.")
                    .build());
        }

        inv.setItem(SLOT_LEAVE, new ItemBuilder(Material.REDSTONE)
                .setName("&cLeave queue")
                .setLore("&7Drop Ranked queue or a challenge.")
                .build());
    }

    private Player leaderOnline(Clan clan) {
        Player leader = Bukkit.getPlayer(clan.getLeader());
        if (leader != null && leader.isOnline()) return leader;
        for (Player p : clan.getOnlineMembers()) {
            if (clan.isCaptain(p.getUniqueId())) return p;
        }
        return null;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        if (event.getView() == null || !TITLE.equals(event.getView().getTitle())) return;
        event.setCancelled(true);
        Player p = (Player) event.getWhoClicked();
        Clan clan = plugin.getClanManager().getClanByPlayer(p);
        if (clan == null) {
            p.closeInventory();
            return;
        }
        InventoryHolder holderObj = event.getInventory().getHolder();
        Holder holder = holderObj instanceof Holder ? (Holder) holderObj : null;
        int slot = event.getRawSlot();
        if (holder != null && holder.slotToMember.containsKey(Integer.valueOf(slot))) {
            if (!clan.isCaptain(p.getUniqueId())) return;
            UUID member = holder.slotToMember.get(Integer.valueOf(slot));
            wager.toggleMember(p, member);
            open(p);
            return;
        }
        if (slot == SLOT_STAKE) {
            if (clan.isCaptain(p.getUniqueId())) {
                wager.cycleStake(p);
                open(p);
            }
            return;
        }
        if (slot == SLOT_QUEUE) {
            WagerManager.QueueEntry queued = wager.getQueue(clan);
            if (queued != null && !clan.isCaptain(p.getUniqueId())
                    && queued.selected.contains(p.getUniqueId())
                    && !queued.ready.contains(p.getUniqueId())) {
                wager.ready(p);
                open(p);
                return;
            }
            if (clan.isCaptain(p.getUniqueId()) && queued == null) {
                p.closeInventory();
                wager.confirmQueue(p);
            }
            return;
        }
        if (slot == SLOT_LEAVE) {
            p.closeInventory();
            wager.leaveQueue(p);
        }
    }

    public static final class Holder implements InventoryHolder {
        final Map<Integer, UUID> slotToMember = new HashMap<Integer, UUID>();
        Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
