package gg.theapex.core.gui;

import gg.theapex.core.managers.MobCoinManager;
import gg.theapex.core.utils.ApexTheme;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;

/**
 * Compatibility placeholder for legacy admin editor API.
 * The active MobShop currently uses {@link MobCoinManager}'s built-in shop flow.
 */
public final class MobShopAdminGUI implements Listener {

    private final MobCoinManager manager;

    public MobShopAdminGUI(MobCoinManager manager) {
        this.manager = manager;
    }

    public void openTab(Player player, String tab) {
        player.sendMessage(ApexTheme.prefix("&eMobShop admin editor is unavailable on this build."));
        if (manager != null) {
            manager.openShop(player);
        }
    }
}
