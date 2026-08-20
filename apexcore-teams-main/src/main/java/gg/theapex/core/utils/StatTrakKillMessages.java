package gg.theapex.core.utils;

import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Pika/Snapcraft-style competitive death lines for StatTrak weapon kills.
 */
public final class StatTrakKillMessages {

    private static final String WEAPON_TOKEN = "%weapon%";
    private static final String PREFIX = "&6&l» ";

    private static final List<String> TEMPLATES = Arrays.asList(
            "&b%victim% &7was turned into statistic &b#%kills% &7by &e%killer%&7's &6%weapon%&7.",
            "&b%victim% &7was completely outclassed by &e%killer%&7's &6%weapon% &a(%kills% Kills)&7.",
            "&b%victim% &7was added to the collection of &e%killer%&7's &6%weapon% &a(%kills% Kills)&7.",
            "&b%victim% &7met their end at &e%killer%&7's &6%weapon% &a(%kills% Kills)&7.",
            "&b%victim% &7couldn't keep up with &e%killer%&7's &6%weapon% &a(%kills% Kills)&7.",
            "&b%victim% &7was deleted by &e%killer%&7's &6%weapon% &a(%kills% Kills)&7.",
            "&b%victim% &7just became kill &b#%kills% &7on &e%killer%&7's &6%weapon%&7.",
            "&b%victim% &7was sent back to spawn by &e%killer%&7's &6%weapon% &a(%kills% Kills)&7.",
            "&b%victim% &7got clipped by &e%killer%&7's &6%weapon% &a(%kills% Kills)&7.",
            "&b%victim% &7was no match for &e%killer%&7's &6%weapon% &a(%kills% Kills)&7.",
            "&b%victim% &7fed &e%killer%&7's &6%weapon% &a(%kills% Kills)&7.",
            "&b%victim% &7was shut down by &e%killer%&7's &6%weapon% &a(%kills% Kills)&7.",
            "&b%victim% &7was vaporized by &e%killer%&7's &6%weapon% &a(%kills% Kills)&7.",
            "&b%victim% &7was outplayed by &e%killer%&7's &6%weapon% &a(%kills% Kills)&7.",
            "&b%victim% &7was folded by &e%killer%&7's &6%weapon% &a(%kills% Kills)&7.",
            "&b%victim% &7was erased by &e%killer%&7's &6%weapon% &a(%kills% Kills)&7."
    );

    private StatTrakKillMessages() {}

    public static TextComponent build(Player victim, Player killer, ItemStack weapon, int kills) {
        String template = TEMPLATES.get(ThreadLocalRandom.current().nextInt(TEMPLATES.size()));
        String filled = template
                .replace("%victim%", victim.getName())
                .replace("%killer%", killer.getName())
                .replace("%kills%", String.valueOf(kills));

        String[] parts = filled.split(WEAPON_TOKEN, -1);
        String weaponName = ItemHoverChatUtil.getDisplayName(weapon);

        TextComponent root = new TextComponent("");
        ItemHoverChatUtil.appendLegacy(root, PREFIX);
        ItemHoverChatUtil.appendLegacy(root, parts[0]);
        root.addExtra(ItemHoverChatUtil.hoverableWeaponName(weapon, weaponName));
        if (parts.length > 1) {
            ItemHoverChatUtil.appendLegacy(root, parts[1]);
        }
        return root;
    }

    public static void broadcast(Player victim, Player killer, ItemStack weapon, int kills) {
        ItemHoverChatUtil.broadcast(build(victim, killer, weapon, kills));
    }
}
