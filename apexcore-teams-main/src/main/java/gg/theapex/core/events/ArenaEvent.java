package gg.theapex.core.events;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.EventManager;
import org.bukkit.entity.Player;

public class ArenaEvent extends GameEvent {

    public ArenaEvent(ApexCore plugin, EventManager manager) {
        super(plugin, manager);
    }

    @Override
    public String getName() { return "Arena"; }
    @Override
    public int getMinPlayers() { return 2; }
    @Override
    public int getMaxPlayers() { return 100; }
    @Override
    public void onStart() {}
    @Override
    public void onStop() {}
    @Override
    public void onPlayerJoin(Player player) {}
    @Override
    public void onPlayerQuit(Player player) {}
    @Override
    public void onPlayerDeath(Player player) {}

    public boolean isActive() { return state == GameState.RUNNING; }
}