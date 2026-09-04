package gg.theapex.core.events;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.EventManager;
import org.bukkit.Location;
import org.bukkit.entity.Player;

public abstract class GameEvent {

    protected final ApexCore plugin;
    protected final EventManager manager;
    protected String mapName;
    protected int minPlayers = 2;
    protected int maxPlayers = 100;

    // --- LEGACY SUPPORT (Required for Fishing/KOTH) ---
    public enum GameState {
        WAITING, STARTING, RUNNING, ENDING
    }
    protected GameState state = GameState.WAITING;
    // ------------------------------------------------------

    public GameEvent(ApexCore plugin, EventManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    public abstract String getName();

    public String getMapName() {
        return mapName;
    }

    // --- NEW SYSTEM METHODS (Default empty to prevent breaking legacy events) ---
    public void onStart() {}
    public void onStop() {}
    public void onPlayerJoin(Player p) {}
    public void onPlayerQuit(Player p) {}
    public void onPlayerDeath(Player p) {}

    /**
     * When {@code false}, {@link gg.theapex.core.listeners.RespawnListener} will not force
     * {@link org.bukkit.GameMode#SPECTATOR} on respawn — the event handles respawn (e.g. OITC).
     * Default matches elimination-style events (FFA/TDM) that spectate after death.
     */
    public boolean useSpectatorRespawnOnDeath() {
        return true;
    }

    /**
     * Respawn location for in-event players when {@link #useSpectatorRespawnOnDeath()} is {@code false}.
     * Return {@code null} to fall back to main spawn in {@code RespawnListener}.
     */
    public Location getInGameRespawnLocation(Player p) {
        return null;
    }

    /**
     * When {@code true}, clan tags / teammate colour / Lunar GPS are stripped for
     * participants while the match is running (solo anti-teaming overlay).
     */
    public boolean hideClanIdentity() {
        return false;
    }

    // --- LEGACY METHODS (Bridging the gap) ---
    public void tick() {
        // Default empty implementation so new events don't crash
        // Old events (Fishing/Koth) will override this
    }

    public void end(String winner) {
        // Bridge legacy 'end(String)' calls to the new manager logic
        manager.endEvent(winner);
    }

    public GameState getState() { return state; }
    public void setState(GameState state) { this.state = state; }

    public void setMinPlayers(int min) { this.minPlayers = min; }
    public void setMaxPlayers(int max) { this.maxPlayers = max; }
    public int getMinPlayers() { return minPlayers; }
    public int getMaxPlayers() { return maxPlayers; }
}