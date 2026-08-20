package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.RPSGame;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.Arrays;
import java.util.Random;
import java.util.UUID;

public class RPSGameGUI implements Listener {

    private final ApexCore plugin;
    private final RPSGame game;
    private final Player creator;
    private final Player challenger;
    private final Inventory inv;

    // STATE MANAGEMENT
    private enum GameState { WAITING, REVEALING, FINISHED }
    private volatile GameState state = GameState.WAITING;

    // MOVES: 0=None, 1=Rock, 2=Paper, 3=Scissors
    private int creatorChoice = 0;
    private int challengerChoice = 0;

    private BukkitTask timerTask;
    private int timer = 10;

    public RPSGameGUI(ApexCore plugin, RPSGame game, Player challenger) {
        this.plugin = plugin;
        this.game = game;
        this.challenger = challenger;
        this.creator = Bukkit.getPlayer(game.getCreator());

        // Fail-safe: If creator is offline when join happens
        if (this.creator == null || !this.creator.isOnline()) {
            this.inv = null;
            return;
        }

        this.inv = Bukkit.createInventory(null, 27, ChatColor.AQUA + "Choose your Move!");
        setupSelectionMenu();

        // Register listeners immediately
        plugin.getServer().getPluginManager().registerEvents(this, plugin);

        // Track this game for server shutdown safety
        plugin.getRPSManager().registerRunningGame(this);
    }

    public void startGame() {
        if (inv == null) {
            plugin.getEconomyManager().deposit(challenger, game.getAmount(), false);
            plugin.getEconomyManager().deposit(Bukkit.getOfflinePlayer(game.getCreator()), game.getAmount(), false);
            if (challenger.isOnline()) {
                challenger.sendMessage(ChatColor.RED + "Game error: Creator is offline. Refunded.");
            }
            shutdown();
            return;
        }

        creator.openInventory(inv);
        challenger.openInventory(inv);

        this.timerTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (state != GameState.WAITING) {
                    this.cancel();
                    return;
                }

                if (timer <= 0) {
                    // Anti-Stall: Force random picks if time runs out
                    if (creatorChoice == 0) creatorChoice = new Random().nextInt(3) + 1;
                    if (challengerChoice == 0) challengerChoice = new Random().nextInt(3) + 1;
                    startRevealAnimation();
                    this.cancel();
                    return;
                }

                if (timer <= 5) {
                    inv.setItem(4, createItem(Material.WATCH, "&eTime left: " + timer + "s"));
                    playSound(Sound.CLICK, 2f);
                }

                timer--;
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    /* -------------------------------------------------------------------------
       EVENT HANDLERS (The Anti-Exploit Layer)
       ------------------------------------------------------------------------- */

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        if (state != GameState.WAITING) return;

        Player p = e.getPlayer();
        if (!isParticipant(p.getUniqueId())) return;

        Player opponent = p.equals(creator) ? challenger : creator;
        if (opponent != null && opponent.isOnline()) {
            opponent.sendMessage(ChatColor.YELLOW + p.getName()
                    + " disconnected — game continues. Random pick if timer runs out.");
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!e.getInventory().equals(inv)) return;
        e.setCancelled(true);

        if (state != GameState.WAITING) return;

        Player p = (Player) e.getWhoClicked();
        ItemStack clicked = e.getCurrentItem();
        if (clicked == null || clicked.getType() == Material.AIR) return;

        int choice = 0;
        if (clicked.getType() == Material.STONE) choice = 1;
        else if (clicked.getType() == Material.PAPER) choice = 2;
        else if (clicked.getType() == Material.SHEARS) choice = 3;

        if (choice != 0) {
            handleSelection(p, choice);
        }
    }

    /* -------------------------------------------------------------------------
       GAME LOGIC
       ------------------------------------------------------------------------- */

    private void handleSelection(Player p, int choice) {
        if (p.equals(creator)) {
            if (creatorChoice != 0) {
                p.sendMessage(ChatColor.RED + "You already selected!");
                return;
            }
            creatorChoice = choice;
            updateStatusSlot(9, creator, true);
        } else if (p.equals(challenger)) {
            if (challengerChoice != 0) {
                p.sendMessage(ChatColor.RED + "You already selected!");
                return;
            }
            challengerChoice = choice;
            updateStatusSlot(17, challenger, true);
        }

        p.sendMessage(ChatColor.GREEN + "You selected: " + getMoveName(choice));
        p.playSound(p.getLocation(), Sound.CLICK, 1f, 1f);

        if (creatorChoice != 0 && challengerChoice != 0) {
            startRevealAnimation();
        }
    }

    public boolean isParticipant(UUID uuid) {
        if (creator != null && creator.getUniqueId().equals(uuid)) return true;
        return challenger != null && challenger.getUniqueId().equals(uuid);
    }

    public void reopen(Player player) {
        if (inv == null || state == GameState.FINISHED || !isParticipant(player.getUniqueId())) return;

        if (state == GameState.WAITING) {
            updateStatusSlot(9, creator, creatorChoice != 0);
            updateStatusSlot(17, challenger, challengerChoice != 0);
            if (timer <= 5) {
                inv.setItem(4, createItem(Material.WATCH, "&eTime left: " + timer + "s"));
            }
            player.openInventory(inv);
            player.sendMessage(ChatColor.YELLOW + "RPS game reopened. Make your choice!");
        } else {
            player.openInventory(inv);
        }
    }

    private void startRevealAnimation() {
        state = GameState.REVEALING;
        HandlerList.unregisterAll(this); // Stop listening to interactions

        // Clear Board for animation
        for (int i = 0; i < 27; i++) inv.setItem(i, createItem(Material.STAINED_GLASS_PANE, " "));

        new BukkitRunnable() {
            int count = 3;
            @Override
            public void run() {
                if (count > 0) {
                    ItemStack counter = createItem(Material.WOOL, "&e&l" + count + "...");
                    counter.setDurability((short) (count == 3 ? 14 : count == 2 ? 1 : 4)); // Red, Orange, Yellow
                    inv.setItem(13, counter);
                    playSound(Sound.NOTE_STICKS, 1f);
                    count--;
                } else {
                    this.cancel();
                    showResults();
                }
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    private void showResults() {
        inv.setItem(11, getMoveItem(creatorChoice, creator.getName()));
        inv.setItem(15, getMoveItem(challengerChoice, challenger.getName()));
        inv.setItem(13, createItem(Material.NETHER_STAR, "&6&lVS"));

        playSound(Sound.EXPLODE, 2f);

        new BukkitRunnable() {
            @Override
            public void run() {
                calculateWinner();
            }
        }.runTaskLater(plugin, 40L); // 2 seconds delay to see results
    }

    private void calculateWinner() {
        if (creatorChoice == challengerChoice) {
            refund("Draw!");
            return;
        }

        Player winner;
        Player loser;

        // Logic: 1=Rock, 2=Paper, 3=Scissors
        // Rock(1) vs Scissors(3) -> Rock Wins
        // Paper(2) vs Rock(1) -> Paper Wins
        // Scissors(3) vs Paper(2) -> Scissors Wins
        if ((creatorChoice == 1 && challengerChoice == 3) ||
                (creatorChoice == 2 && challengerChoice == 1) ||
                (creatorChoice == 3 && challengerChoice == 2)) {
            winner = creator;
            loser = challenger;
        } else {
            winner = challenger;
            loser = creator;
        }

        payout(winner, loser);
    }

    private void payout(Player winner, Player loser) {
        state = GameState.FINISHED;

        String winName = winner.getName();
        String losName = loser.getName();
        double totalPot = game.getAmount() * 2;
        double housePct = plugin.getConfig().getDouble("economy.gambling-house-percent", 3.0) / 100.0;
        if (housePct < 0) housePct = 0;
        if (housePct > 0.5) housePct = 0.5;
        double payoutAmt = totalPot * (1.0 - housePct);
        String payoutFmt = String.format("%,.0f", payoutAmt);
        String betFmt = String.format("%,.0f", game.getAmount());

        plugin.getEconomyManager().deposit(winner, payoutAmt, false);

        if (winner.isOnline()) {
            winner.playSound(winner.getLocation(), Sound.LEVEL_UP, 1f, 1f);
            winner.playSound(winner.getLocation(), Sound.FIREWORK_BLAST, 0.9f, 1f);
            winner.sendMessage("");
            winner.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&a&l★ YOU WON RPS!"));
            winner.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&7You won &a$" + payoutFmt + " &7from &c" + losName));
            winner.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&8(+$" + payoutFmt + " added to your balance)"));
            winner.sendMessage("");
        }

        if (loser.isOnline()) {
            loser.sendMessage("");
            loser.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&c&l✘ YOU LOST RPS."));
            loser.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&7You lost &c$" + betFmt + " &7to &a" + winName));
            loser.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&8Better luck next time."));
            loser.sendMessage("");
        }

        if (game.getAmount() >= 1_000) {
            Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                    "&6&l★ HIGH ROLLER &8» &a" + winName
                            + " &7won &2$" + payoutFmt
                            + " &7in RPS against &c" + losName + "&7!"));
        }

        shutdown();
    }

    private void refund(String reason) {
        state = GameState.FINISHED;
        plugin.getEconomyManager().deposit(creator, game.getAmount(), false);
        plugin.getEconomyManager().deposit(challenger, game.getAmount(), false);

        if (creator.isOnline()) creator.sendMessage(ChatColor.YELLOW + reason + " Refunded.");
        if (challenger.isOnline()) challenger.sendMessage(ChatColor.YELLOW + reason + " Refunded.");

        shutdown();
    }

    /**
     * Called by RPSManager on server shutdown to force refund.
     */
    public void forceRefund() {
        if (state == GameState.FINISHED) return;
        state = GameState.FINISHED;

        // Close inventories to prevent stuck items
        if (creator != null && creator.isOnline()) creator.closeInventory();
        if (challenger != null && challenger.isOnline()) challenger.closeInventory();

        // Refund
        plugin.getEconomyManager().deposit(creator, game.getAmount(), false);
        plugin.getEconomyManager().deposit(challenger, game.getAmount(), false);

        shutdown();
    }

    private void shutdown() {
        if (creator != null && creator.isOnline()) creator.closeInventory();
        if (challenger != null && challenger.isOnline()) challenger.closeInventory();
        HandlerList.unregisterAll(this);
        plugin.getRPSManager().unregisterRunningGame(this);
    }

    // --- HELPERS ---

    private void setupSelectionMenu() {
        ItemStack glass = createItem(Material.STAINED_GLASS_PANE, " ");
        for(int i=0; i<27; i++) inv.setItem(i, glass);

        inv.setItem(11, createItem(Material.STONE, "&7&lROCK", "&eClick to select!"));
        inv.setItem(13, createItem(Material.PAPER, "&f&lPAPER", "&eClick to select!"));
        inv.setItem(15, createItem(Material.SHEARS, "&c&lSCISSORS", "&eClick to select!"));

        updateStatusSlot(9, creator, false);
        updateStatusSlot(17, challenger, false);
    }

    private void updateStatusSlot(int slot, Player p, boolean ready) {
        if (ready) {
            ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 5); // Green Pane
            ItemMeta meta = item.getItemMeta();
            meta.setDisplayName(ChatColor.GREEN + "✔ " + p.getName() + " IS READY");
            item.setItemMeta(meta);
            inv.setItem(slot, item);
        } else {
            ItemStack item = new ItemStack(Material.SKULL_ITEM, 1, (short) 3); // Head
            SkullMeta meta = (SkullMeta) item.getItemMeta();
            meta.setOwner(p.getName());
            meta.setDisplayName(ChatColor.YELLOW + "Waiting for " + p.getName() + "...");
            item.setItemMeta(meta);
            inv.setItem(slot, item);
        }
    }

    private String getMoveName(int i) {
        if (i == 1) return "Rock";
        if (i == 2) return "Paper";
        if (i == 3) return "Scissors";
        return "Unknown";
    }

    private ItemStack getMoveItem(int i, String ownerName) {
        Material mat = Material.STONE;
        String name = "&7Rock";
        if (i == 2) { mat = Material.PAPER; name = "&fPaper"; }
        if (i == 3) { mat = Material.SHEARS; name = "&cScissors"; }
        return createItem(mat, name + " &7(" + ownerName + ")");
    }

    private ItemStack createItem(Material mat, String name, String... lore) {
        ItemStack i = new ItemStack(mat);
        ItemMeta m = i.getItemMeta();
        m.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        if (lore != null) m.setLore(Arrays.asList(lore));
        i.setItemMeta(m);
        return i;
    }

    private void playSound(Sound s, float pitch) {
        if (creator != null && creator.isOnline()) creator.playSound(creator.getLocation(), s, 1f, pitch);
        if (challenger != null && challenger.isOnline()) challenger.playSound(challenger.getLocation(), s, 1f, pitch);
    }
}
