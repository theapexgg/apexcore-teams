package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

public class FilterManager {

    private final ApexCore plugin;

    public FilterManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void toggleFilter(Player player) {
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        if (data == null) return;

        boolean newState = !data.isFilterEnabled();
        data.setFilterEnabled(newState);
        plugin.getPlayerDataManager().saveDataDirectly(data);

        player.sendMessage(ChatUtil.color(newState ? "&aItem filter enabled." : "&cItem filter disabled."));
    }

    public void addJunkItem(Player player, String materialName) {
        Material mat = Material.matchMaterial(materialName);
        if (mat == null) {
            player.sendMessage(ChatUtil.color("&cInvalid item name."));
            return;
        }
        addItem(player, mat);
    }

    public void addItem(Player player, Material mat) {
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        if (data == null) return;

        if (data.getJunkFilter().contains(mat.name())) {
            player.sendMessage(ChatUtil.color("&cThat item is already filtered."));
            return;
        }

        data.addJunkItem(mat.name());
        plugin.getPlayerDataManager().saveDataDirectly(data);
        player.sendMessage(ChatUtil.color("&aAdded &f" + mat.name() + " &ato filter."));
    }

    public void removeJunkItem(Player player, String materialName) {
        Material mat = Material.matchMaterial(materialName);
        if (mat == null) {
            player.sendMessage(ChatUtil.color("&cInvalid item name."));
            return;
        }
        removeItem(player, mat);
    }

    public void removeItem(Player player, Material mat) {
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        if (data == null) return;

        if (!data.getJunkFilter().contains(mat.name())) {
            player.sendMessage(ChatUtil.color("&cThat item is not in your filter."));
            return;
        }

        data.removeJunkItem(mat.name());
        plugin.getPlayerDataManager().saveDataDirectly(data);
        player.sendMessage(ChatUtil.color("&aRemoved &f" + mat.name() + " &afrom filter."));
    }

    public boolean isFiltered(Player player, Material mat) {
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        if (data == null || !data.isFilterEnabled()) return false;
        return data.isJunkItem(mat);
    }

    public boolean shouldBlockPickup(Player player, Material mat) {
        return isFiltered(player, mat);
    }

    public void listFilter(Player player) {
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        if (data == null) return;

        player.sendMessage(ChatUtil.color("&6&lFilter List:"));
        for (String s : data.getJunkFilter()) {
            player.sendMessage(ChatUtil.color("&7- &f" + s));
        }
    }

    public List<String> getFilterList(Player player) {
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        if (data == null) return new ArrayList<>();
        return new ArrayList<>(data.getJunkFilter());
    }
}