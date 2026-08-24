package gg.theapex.core.listeners;

import gg.theapex.core.managers.EventManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public class LobbyListener implements Listener {

    private final EventManager manager;

    // Commands blocked while in event lobby / Sumo pre-fight flow.
    // Covers common aliases from external plugins too (/ec, /enderchest, /pv, etc.).
    private static final Set<String> BLOCKED_LOBBY_COMMANDS = new HashSet<>(Arrays.asList(
            "ec", "echest", "enderchest",
            "pv", "playervault", "vault", "vaults", "pvault",
            "shop", "market", "mobshop", "kit", "kits",
            "tinker", "auction", "auctions", "ah", "trade", "coinflip",
            "fix", "repair", "enchant", "enchantlist", "xpbottle",
            "crate", "crates", "envoy", "gift", "gifts"
    ));
    private static final Set<String> ALLOWED_LOBBY_COMMANDS = new HashSet<>(Arrays.asList(
            "event", "minigame", "mg", "leave", "unspec", "unspectate",
            "spawn", "home", "hub",
            "msg", "tell", "w", "r", "reply", "report", "help"
    ));

    public LobbyListener(EventManager manager) {
        this.manager = manager;
    }

    // 3. Prevent using item/economy commands that would let players smuggle gear
    //    into events, or smuggle the event kit OUT (/ec, /pv, /trade, /ah mid-match).
    //    Event players are never combat-tagged, so CombatManager's list never applies.
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        if (!manager.isPlayerInEvent(p)) return;

        String raw = e.getMessage();
        if (raw == null || raw.length() < 2 || raw.charAt(0) != '/') return;

        String root = raw.substring(1).split(" ")[0].toLowerCase();
        if (root.contains(":")) root = root.substring(root.indexOf(':') + 1);

        // LMS finale runs on real gear with real-world rules — only deny the
        // stash/sell commands that would dodge the death drop.
        if (manager.isEventRunning() && manager.isServerLmsEvent()) {
            if (BLOCKED_LOBBY_COMMANDS.contains(root)) {
                e.setCancelled(true);
                p.sendMessage(ChatUtil.color("&c&l! &7You cannot use &f/" + root + " &7during the Season Finale."));
            }
            return;
        }

        // Lobby AND live minigame: hard block known smuggle commands, and
        // default-deny everything except a tiny whitelist.
        if (BLOCKED_LOBBY_COMMANDS.contains(root) || !ALLOWED_LOBBY_COMMANDS.contains(root)) {
            e.setCancelled(true);
            p.sendMessage(ChatUtil.color("&c&l! &7You cannot use &f/" + root + " &7while in a minigame."));
        }
    }

    // 1. Prevent TAKING any kind of damage (Fall, Fire, Void, Etc.)
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onAnyDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        Player victim = (Player) e.getEntity();

        // If player is waiting in lobby (In event, but event not started)
        if (manager.isPlayerInEvent(victim) && !manager.isEventRunning()) {
            e.setCancelled(true);
            victim.setFireTicks(0); // Extinguish if on fire
        }
    }

    // 2. Prevent DEALING damage (PvP)
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onAttack(EntityDamageByEntityEvent e) {
        Player attacker = null;
        if (e.getDamager() instanceof Player) {
            attacker = (Player) e.getDamager();
        } else if (e.getDamager() instanceof Projectile) {
            Projectile projectile = (Projectile) e.getDamager();
            if (projectile.getShooter() instanceof Player) {
                attacker = (Player) projectile.getShooter();
            }
        }

        Player victim = null;
        if (e.getEntity() instanceof Player) victim = (Player) e.getEntity();

        // Case A: Attacker is in Lobby (Cannot hit anyone)
        if (attacker != null && manager.isPlayerInEvent(attacker) && !manager.isEventRunning()) {
            e.setCancelled(true);
            return;
        }

        // Case B: Victim is in Lobby (Cannot be hit by anyone)
        if (victim != null && manager.isPlayerInEvent(victim) && !manager.isEventRunning()) {
            e.setCancelled(true);
        }
    }
}