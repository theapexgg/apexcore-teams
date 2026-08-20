package gg.theapex.core.websiteverify;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Confirms website registration codes with apex-api.
 * Realms-only when {@code website-verify.allow-verify} is true.
 */
public final class WebsiteVerifyManager {

    private final ApexCore plugin;

    public WebsiteVerifyManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    public boolean isAllowVerify() {
        return plugin.getConfig().getBoolean("website-verify.allow-verify", true);
    }

    public void handleCommand(Player player, String[] args) {
        if (!plugin.getConfig().getBoolean("website-verify.enabled", true)) {
            player.sendMessage(ChatUtil.color("&c&lWEBSITE &8» &7Website verification is disabled."));
            return;
        }

        if (!isAllowVerify()) {
            player.sendMessage(ChatUtil.color("&6&lWEBSITE &8» &7Go to &fRealms &7(Campaign or Gauntlet) to verify."));
            player.sendMessage(ChatUtil.color("&8(&7Hub cannot verify website accounts&8)"));
            return;
        }

        if (args.length == 0) {
            player.sendMessage(ChatUtil.color("&6&lWEBSITE &8» &7Usage: &f/website <code>"));
            player.sendMessage(ChatUtil.color("&7Get a code at &ftheapex.gg/register"));
            return;
        }

        String code = String.join("", args).trim().toUpperCase();
        if (code.length() < 4 || code.length() > 16) {
            player.sendMessage(ChatUtil.color("&c&lWEBSITE &8» &7Invalid code."));
            return;
        }

        player.sendMessage(ChatUtil.color("&6&lWEBSITE &8» &7Checking code..."));
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> confirm(player, code));
    }

    private void confirm(Player player, String code) {
        String apiUrl = plugin.getConfig().getString("website-verify.api-url", "").trim();
        String secret = plugin.getConfig().getString("website-verify.api-secret", "").trim();
        if (apiUrl.isEmpty() || secret.isEmpty() || "change-me".equals(secret)) {
            Bukkit.getScheduler().runTask(plugin, () ->
                    player.sendMessage(ChatUtil.color("&c&lWEBSITE &8» &7Verification API is not configured.")));
            return;
        }

        try {
            URL url = new URL(apiUrl.replaceAll("/$", "") + "/api/internal/website-verify");
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(5000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("X-Api-Secret", secret);

            String body = "{\"code\":\"" + escape(code) + "\",\"uuid\":\"" + escape(player.getUniqueId().toString())
                    + "\",\"ign\":\"" + escape(player.getName()) + "\"}";
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(bytes);
            }

            int status = conn.getResponseCode();
            final boolean ok = status >= 200 && status < 300;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;
                if (ok) {
                    player.sendMessage(ChatUtil.color("&a&lWEBSITE &8» &7Account verified! Return to &ftheapex.gg &7to finish login."));
                } else {
                    player.sendMessage(ChatUtil.color("&c&lWEBSITE &8» &7Unknown or expired code. Start again on the website."));
                }
            });
            conn.disconnect();
        } catch (Exception e) {
            plugin.getLogger().warning("[WebsiteVerify] Confirm failed: " + e.getMessage());
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    player.sendMessage(ChatUtil.color("&c&lWEBSITE &8» &7Could not reach the website API. Try again later."));
                }
            });
        }
    }

    private static String escape(String raw) {
        if (raw == null) return "";
        return raw.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
