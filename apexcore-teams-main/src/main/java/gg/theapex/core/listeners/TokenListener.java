package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.events.TDMEvent;
import gg.theapex.core.managers.EventManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Random;

public class TokenListener implements Listener {

    private final ApexCore plugin;
    private final EventManager manager;
    private final Random random = new Random();

    public TokenListener(ApexCore plugin) {
        this.plugin = plugin;
        this.manager = plugin.getEventManager();
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        // 1. Check Action (Must be Right Click)
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        Player p = e.getPlayer();
        ItemStack item = p.getItemInHand();

        // 2. Check Item Existence
        if (item == null || item.getType() == Material.AIR) return;

        // 3. Load Config Values
        String configMat = plugin.getConfig().getString("settings.token_material", "NETHER_STAR");
        String configName = ChatUtil.color(plugin.getConfig().getString("settings.token_name", "&6&lEvent Token"));

        // 4. Compare Material (Robust check)
        if (item.getType().name().equalsIgnoreCase(configMat)) {

            // 5. Compare Name
            if (item.hasItemMeta() && item.getItemMeta().hasDisplayName()) {
                String handName = item.getItemMeta().getDisplayName();

                if (handName.equals(configName)) {
                    e.setCancelled(true); // Stop standard interaction

                    // 6. Check if Event Running
                    if (manager.getCurrentEvent() != null) {
                        p.sendMessage(ChatUtil.color("&cAn event is already active!"));
                        return;
                    }

                    // 7. Consume Token
                    if (item.getAmount() > 1) {
                        item.setAmount(item.getAmount() - 1);
                    } else {
                        p.setItemInHand(null);
                    }
                    p.updateInventory();

                    // 8. Start Event
                    startRandomEvent(p);
                }
            }
        }
    }

    private void startRandomEvent(Player p) {
        // Pick Map
        List<String> maps = manager.getMaps("tdm");
        String map = maps.isEmpty() ? "Default" : maps.get(random.nextInt(maps.size()));

        // Load Settings
        int min = plugin.getConfig().getInt("events.tdm.min_players", 2);
        int max = plugin.getConfig().getInt("events.tdm.max_players", 100);

        // Host
        TDMEvent event = new TDMEvent(plugin, manager, map);
        event.setMinPlayers(min);
        event.setMaxPlayers(max);

        manager.hostEvent(event);

        p.sendMessage(ChatUtil.color("&a&lTOKEN USED! &7Hosting TDM on map: &f" + map));
        p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1f);
    }
}