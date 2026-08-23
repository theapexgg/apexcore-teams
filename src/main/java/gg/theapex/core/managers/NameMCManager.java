package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class NameMCManager {

    private final ApexCore plugin;
    private final String SERVER_IP = "play.theapex.gg";
    private final String API_URL = "https://api.namemc.com/server/" + SERVER_IP + "/likes?profile=";
    /** Prevents concurrent /namemc verifies from double-paying before the claim flag is set. */
    private final Set<UUID> verifyInFlight = ConcurrentHashMap.newKeySet();

    public NameMCManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void verifyLike(Player p) {
        UUID uuid = p.getUniqueId();
        PlayerData data = plugin.getPlayerDataManager().getData(uuid);

        // 1. Check if already claimed
        if (data.hasClaimedNameMC()) {
            p.sendMessage(ChatColor.RED + "You have already claimed your NameMC reward!");
            return;
        }
        if (!verifyInFlight.add(uuid)) {
            p.sendMessage(ChatColor.GRAY + "NameMC verification already in progress...");
            return;
        }

        p.sendMessage(ChatColor.GRAY + "Verifying like on NameMC...");

        // 2. Run Async Check
        new BukkitRunnable() {
            @Override
            public void run() {
                boolean liked = checkAPI(uuid);

                // Return to Main Thread
                new BukkitRunnable() {
                    @Override
                    public void run() {
                        try {
                            if (!p.isOnline()) return;
                            PlayerData latest = plugin.getPlayerDataManager().getData(uuid);
                            if (latest == null) return;
                            if (latest.hasClaimedNameMC()) {
                                p.sendMessage(ChatColor.RED + "You have already claimed your NameMC reward!");
                                return;
                            }
                            if (liked) {
                                claimReward(p, latest);
                            } else {
                                sendLikeInstructions(p);
                            }
                        } finally {
                            verifyInFlight.remove(uuid);
                        }
                    }
                }.runTask(plugin);
            }
        }.runTaskAsynchronously(plugin);
    }

    private boolean checkAPI(UUID uuid) {
        try {
            URL url = new URL(API_URL + uuid.toString());
            HttpURLConnection connection = (HttpURLConnection) url.openConnection();

            // 1.8.8 Compatible Headers (no setUserAgent)
            connection.setRequestMethod("GET");
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (ApexCore)"); // ✅ Works
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);

            BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream()));
            String result = reader.readLine();
            reader.close();

            return result != null && result.equalsIgnoreCase("true");

        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }



    private void claimReward(Player p, PlayerData data) {
        // Atomic one-shot: only the first successful claim pays out.
        synchronized (data) {
            if (data.hasClaimedNameMC()) return;
            data.setClaimedNameMC(true);
        }

        // Persist claim flag immediately so a relog before the next autosave cannot re-claim.
        plugin.getPlayerDataManager().savePlayer(p.getUniqueId());

        // $500 economy deposit
        plugin.getEconomyManager().deposit(p, 500);

        // Probabilistic crate key (89% vote, 6% kill, 4% event)
        double rand = Math.random();
        String keyType;
        if (rand < 0.89) {
            keyType = "vote";
        } else if (rand < 0.95) {
            keyType = "kill";
        } else {
            keyType = "event";
        }
        if (plugin.getCrateManager() != null && plugin.getCrateManager().getCrate(keyType) != null) {
            plugin.getCrateManager().giveKey(p, keyType, 1);
        } else {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "crate key " + p.getName() + " " + keyType + " 1");
        }

        String keyName = keyType.substring(0, 1).toUpperCase() + keyType.substring(1) + " Key";

        p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1f);
        p.sendMessage("");
        p.sendMessage(ChatColor.GREEN + "" + ChatColor.BOLD + "THANK YOU! " + ChatColor.GRAY + "NameMC Like verified.");
        p.sendMessage(ChatColor.GRAY + "You received " + ChatColor.GREEN + "$500" + ChatColor.GRAY + " and " + ChatColor.WHITE + "1x " + keyName + ChatColor.GRAY + "!");
        p.sendMessage("");

        Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                "&a&lNAMEMC &8» &f" + p.getName()
                        + " &7liked us and received &a$500 &7and &f1x " + keyName + "&7! &8(&7/namemc&8)"));
    }


    public void sendLikeInstructions(Player p) {
        p.sendMessage("");
        p.sendMessage(ChatColor.RED + "You haven't liked the server yet!");
        p.sendMessage(ChatColor.GRAY + "1. Go to: " + ChatColor.AQUA + "https://namemc.com/server/" + SERVER_IP);
        p.sendMessage(ChatColor.GRAY + "2. Log in and click the " + ChatColor.GREEN + "Like" + ChatColor.GRAY + " button");
        p.sendMessage(ChatColor.GRAY + "3. Type " + ChatColor.YELLOW + "/namemc" + ChatColor.GRAY + " again to claim reward");
        p.sendMessage("");
        p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
    }
}
