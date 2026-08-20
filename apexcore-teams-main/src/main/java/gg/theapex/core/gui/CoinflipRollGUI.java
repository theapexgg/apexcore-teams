package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.CoinflipGame;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Effect;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.Random;

public class CoinflipRollGUI {

    private final ApexCore    plugin;
    private final CoinflipGame game;
    private final Player      creator;
    private final Player      challenger;
    private final Inventory   inv;

    // ── Animation timing ─────────────────────────────────────────────────────
    // Phase 1 (frames 0-14):  1 tick/frame  — pure blur, can't read names
    // Phase 2 (frames 15-27): 2-5 ticks     — starting to slow, excitement
    // Phase 3 (frames 28-40): 7-14 ticks    — obvious slowdown, tension builds
    // Phase 4 (frames 41-47): 18-60 ticks   — nail-biting crawl to final
    private static final int[] FRAME_DELAYS = {
            1,  1,  1,  1,  1,  1,  1,  1,   // blur (can't read names)
            2,  2,  2,  2,  2,                // mild slowdown
            3,  3,  3,  3,                    // slowing
            4,  4,  4,                        // more slowing
            5,  5,                            // approaching tension
            7,  7,                            // tension begins
            10, 10,                           // heartbeat
            15, 20, 28, 38                    // nail-biting crawl to stop
    };


    private static final int TAPE_LENGTH  = 100;
    private static final int WINDOW_SIZE  = 9;
    private static final int CENTER_SLOT  = 4;   // slot within window (0-indexed)
    private static final int STOP_FRAME = FRAME_DELAYS.length - 1; // = 29


    private int  currentFrame          = 0;
    private int  ticksUntilNextFrame;
    private boolean frameAdvancedThisTick = false;

    private final boolean     creatorWins;
    private BukkitRunnable    task;
    private boolean           finished = false;

    private ItemStack creatorSkull;
    private ItemStack challengerSkull;
    private final ItemStack[] tape = new ItemStack[TAPE_LENGTH];

    public static final class RollHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    public CoinflipRollGUI(ApexCore plugin, CoinflipGame game, Player challenger) {
        this.plugin        = plugin;
        this.game          = game;
        this.challenger    = challenger;
        this.creator       = Bukkit.getPlayer(game.getCreator());
        this.inv           = Bukkit.createInventory(new RollHolder(), 27,
                ChatColor.DARK_GRAY + "⚙ Flipping Coin...");
        this.creatorWins           = new Random().nextBoolean();
        this.ticksUntilNextFrame   = FRAME_DELAYS[0];

        setupSkulls();
        buildTape();
        renderFrame();
        renderPointers();
        renderBackground((short) 7);
    }

    // ── Setup ─────────────────────────────────────────────────────────────────

    private void setupSkulls() {
        creatorSkull    = buildSkull(game.getCreatorName(), ChatColor.AQUA);
        challengerSkull = buildSkull(challenger.getName(),  ChatColor.RED);
    }

    private ItemStack buildSkull(String owner, ChatColor color) {
        ItemStack skull = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta  = (SkullMeta) skull.getItemMeta();
        meta.setOwner(owner);
        meta.setDisplayName(color + "" + ChatColor.BOLD + owner);
        skull.setItemMeta(meta);
        return skull;
    }

    /**
     * Builds tape so the winner lands exactly under CENTER_SLOT at STOP_FRAME.
     * Tape alternates winner/loser, parity is fixed so winner is guaranteed center.
     */
    private void buildTape() {
        int winnerTapeIndex = STOP_FRAME + CENTER_SLOT;

        ItemStack winner = creatorWins ? creatorSkull : challengerSkull;
        ItemStack loser  = creatorWins ? challengerSkull : creatorSkull;

        // Fill alternating
        for (int i = 0; i < TAPE_LENGTH; i++) {
            tape[i] = (i % 2 == 0) ? winner : loser;
        }

        // Fix parity: ensure winner is at winnerTapeIndex
        String expectedName = creatorWins ? game.getCreatorName() : challenger.getName();
        String actualName   = ChatColor.stripColor(
                tape[winnerTapeIndex].getItemMeta().getDisplayName());

        if (!actualName.equals(expectedName)) {
            // Flip alternation
            for (int i = 0; i < TAPE_LENGTH; i++) {
                tape[i] = (i % 2 == 0) ? loser : winner;
            }
        }
    }

    // ── Animation ─────────────────────────────────────────────────────────────

    public void start() {
        if (creator    != null && creator.isOnline())    creator.openInventory(inv);
        if (challenger != null && challenger.isOnline()) challenger.openInventory(inv);

        task = new BukkitRunnable() {
            @Override
            public void run() {
                if (finished) { cancel(); return; }

                ticksUntilNextFrame--;
                frameAdvancedThisTick = false;

                if (ticksUntilNextFrame <= 0) {
                    frameAdvancedThisTick = true;

                    // ── FINAL FRAME ────────────────────────────────────────
                    if (currentFrame >= STOP_FRAME) {
                        finished = true;
                        cancel();

                        renderFrame();
                        renderPointers();
                        renderBackground(creatorWins ? (short) 3 : (short) 14);
                        pushToPlayers();

                        // 1 tick pause → dramatic announcement → 3s display → close
                        Bukkit.getScheduler().runTaskLater(plugin, () -> {
                            determineWinner();
                            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                                closeBoth();
                                plugin.getCoinflipManager().unregisterRoll(CoinflipRollGUI.this);
                            }, 80L); // 4 seconds to read result
                        }, 5L);
                        return;
                    }

                    currentFrame++;
                    ticksUntilNextFrame = FRAME_DELAYS[currentFrame];

                    renderFrame();
                    renderPointers();
                    handleBackground();
                    handleSound();
                }

                pushToPlayers();
            }
        };
        task.runTaskTimer(plugin, 0L, 1L);
    }

    private void handleBackground() {
        int delay = FRAME_DELAYS[currentFrame];

        if (delay <= 2) {
            // ── BLUR PHASE: rapidly alternate between player colors ────────
            renderBackground(currentFrame % 2 == 0 ? (short) 3 : (short) 14);

        } else if (delay <= 10) {
            // ── SLOWDOWN: show whose skull is under the center peg ─────────
            String centerName = ChatColor.stripColor(
                    tape[currentFrame + CENTER_SLOT].getItemMeta().getDisplayName());
            boolean creatorCenter = centerName.equals(game.getCreatorName());
            renderBackground(creatorCenter ? (short) 3 : (short) 14);

        } else {
            // ── TENSION: flicker glass with suspense effect ────────────────
            // Flash between gray and the player under center
            String centerName = ChatColor.stripColor(
                    tape[currentFrame + CENTER_SLOT].getItemMeta().getDisplayName());
            boolean creatorCenter = centerName.equals(game.getCreatorName());

            // On even ticks flicker to neutral, odd ticks show player color
            long serverTick = plugin.getServer().getWorlds().get(0).getFullTime();
            if (serverTick % 3 == 0) {
                renderBackground((short) 7); // gray flicker
            } else {
                renderBackground(creatorCenter ? (short) 3 : (short) 14);
            }
        }
    }

    private void handleSound() {
        int delay = FRAME_DELAYS[currentFrame];

        if (delay <= 2) {
            // Rapid fire clicks — rising pitch
            float pitch = 0.6f + ((float) currentFrame / STOP_FRAME) * 1.2f;
            playSound(Sound.NOTE_STICKS, Math.min(2.0f, pitch));

        } else if (delay <= 6) {
            // Slowing clicks — slight pitch decay
            float pitch = 1.8f - ((float)(currentFrame - 20) / 30f) * 0.8f;
            playSound(Sound.NOTE_STICKS, Math.max(0.8f, pitch));

        } else if (delay <= 14) {
            // Tension: deeper click sound
            playSound(Sound.NOTE_BASS_DRUM, 1.0f);

        } else {
            // Nail-biting crawl: heartbeat
            if (delay >= 24) {
                playSound(Sound.NOTE_BASS, 0.8f);
                // Short delay then second heartbeat beat
                Bukkit.getScheduler().runTaskLater(plugin, () ->
                        playSound(Sound.NOTE_BASS, 0.6f), 4L);
            } else {
                playSound(Sound.NOTE_BASS_DRUM, 0.7f);
            }
        }
    }

    // ── Winner ────────────────────────────────────────────────────────────────

    public void forceFinish() {
        if (finished) return;
        finished = true;
        if (task != null) task.cancel();
        determineWinner();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            closeBoth();
            plugin.getCoinflipManager().unregisterRoll(this);
        }, 80L);
    }

    private void determineWinner() {
        Player winner  = creatorWins ? creator   : challenger;
        Player loser   = creatorWins ? challenger : creator;
        String winName = creatorWins ? game.getCreatorName() : challenger.getName();
        String losName = creatorWins ? challenger.getName()  : game.getCreatorName();

        double total    = game.getAmount() * 2;
        double housePct = plugin.getConfig().getDouble("economy.gambling-house-percent", 3.0) / 100.0;
        if (housePct < 0) housePct = 0;
        if (housePct > 0.5) housePct = 0.5;
        double payoutAmt = total * (1.0 - housePct);
        String totalFmt = String.format("%,.0f", payoutAmt);
        String betFmt   = String.format("%,.0f", game.getAmount());

        // Lock background to winner color
        renderBackground(creatorWins ? (short) 3 : (short) 14);
        pushToPlayers();

        // Sounds
        playSound(Sound.LEVEL_UP,       1.0f);
        playSound(Sound.FIREWORK_BLAST, 0.9f);
        Bukkit.getScheduler().runTaskLater(plugin, () ->
                playSound(Sound.FIREWORK_TWINKLE, 1.0f), 5L);

        // Particles for winner
        if (winner != null && winner.isOnline()) playWinParticles(winner);

        // Pay winner
        plugin.getEconomyManager().deposit(
                creatorWins
                        ? Bukkit.getOfflinePlayer(game.getCreator())
                        : Bukkit.getOfflinePlayer(challenger.getUniqueId()),
                payoutAmt,
                false
        );

        // ── Winner message ─────────────────────────────────────────────────
        if (winner != null && winner.isOnline()) {
            winner.sendMessage("");
            winner.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&a&l★ YOU WON THE COINFLIP!"));
            winner.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&7You won &a$" + totalFmt + " &7from &c" + losName));
            winner.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&8(+$" + totalFmt + " added to your balance)"));
            winner.sendMessage("");
        }

        // ── Loser message ──────────────────────────────────────────────────
        if (loser != null && loser.isOnline()) {
            loser.sendMessage("");
            loser.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&c&l✘ YOU LOST THE COINFLIP."));
            loser.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&7You lost &c$" + betFmt + " &7to &a" + winName));
            loser.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&8Better luck next time."));
            loser.sendMessage("");
        }

        // ── High roller broadcast ──────────────────────────────────────────
        if (game.getAmount() >= 1_000) {
            Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                    "&6&l★ HIGH ROLLER &8» &a" + winName
                            + " &7won &2$" + totalFmt
                            + " &7in a coinflip against &c" + losName + "&7!"));
        }

        // ── Update inventory title with result ─────────────────────────────
        // (1.8: can't update title — update the center pane instead)
        inv.setItem(13, buildResultPane(winName, payoutAmt, creatorWins));
        pushToPlayers();
    }

    private ItemStack buildResultPane(String winnerName, double total, boolean creatorWon) {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1,
                (short)(creatorWon ? 3 : 14));
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&',
                "&a&l" + winnerName + " WINS!"));
        java.util.List<String> lore = new java.util.ArrayList<>();
        lore.add(ChatColor.translateAlternateColorCodes('&',
                "&7+$" + String.format("%,.0f", total)));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    // ── Rendering ─────────────────────────────────────────────────────────────

    private void renderFrame() {
        for (int i = 0; i < WINDOW_SIZE; i++) {
            int tapeIndex = currentFrame + i;
            if (tapeIndex < TAPE_LENGTH) {
                inv.setItem(9 + i, tape[tapeIndex]);
            }
        }
    }

    private void renderPointers() {
        inv.setItem(4,  makePane((short) 5, ChatColor.GREEN + "" + ChatColor.BOLD + "▼ WINNER ▼"));
        inv.setItem(22, makePane((short) 5, ChatColor.GREEN + "" + ChatColor.BOLD + "▲ WINNER ▲"));
    }

    private void renderBackground(short color) {
        ItemStack pane = makePane(color, " ");
        // Slots: row 1 (0-8 excl 4), row 3 (18-26 excl 22)
        int[] topSlots    = {0, 1, 2, 3, 5, 6, 7, 8};
        int[] bottomSlots = {18, 19, 20, 21, 23, 24, 25, 26};
        for (int s : topSlots)    inv.setItem(s, pane);
        for (int s : bottomSlots) inv.setItem(s, pane);
    }

    private void pushToPlayers() {
        if (creator    != null && creator.isOnline()
                && creator.getOpenInventory().getTopInventory().equals(inv))
            creator.updateInventory();
        if (challenger != null && challenger.isOnline()
                && challenger.getOpenInventory().getTopInventory().equals(inv))
            challenger.updateInventory();
    }

    private void closeBoth() {
        if (creator    != null && creator.isOnline())    creator.closeInventory();
        if (challenger != null && challenger.isOnline()) challenger.closeInventory();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private void playWinParticles(Player p) {
        if (p == null || !p.isOnline()) return;
        p.getWorld().spigot().playEffect(
                p.getLocation().add(0, 1, 0),
                Effect.FIREWORKS_SPARK, 0, 0,
                0.5f, 0.5f, 0.5f, 0.1f, 80, 16
        );
    }

    private void playSound(Sound sound, float pitch) {
        if (creator    != null && creator.isOnline())
            creator.playSound(creator.getLocation(), sound, 1f, pitch);
        if (challenger != null && challenger.isOnline())
            challenger.playSound(challenger.getLocation(), sound, 1f, pitch);
    }

    private ItemStack makePane(short data, String name) {
        ItemStack pane = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta  meta = pane.getItemMeta();
        meta.setDisplayName(name);
        pane.setItemMeta(meta);
        return pane;
    }
}
