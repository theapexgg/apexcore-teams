package gg.theapex.core.managers;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import gg.theapex.core.ApexCore;
import gg.theapex.core.data.AwardedBalanceEntry;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.data.TebexGiftCard;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Tebex Plugin API gift cards — create / lookup / void store-credit codes.
 *
 * <p>Auth: {@code X-Tebex-Secret} (game server secret), not Checkout private key.
 */
public class TebexGiftCardManager {

    private static final String API_BASE = "https://plugin.tebex.io/gift-cards";

    private final ApexCore plugin;

    public TebexGiftCardManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    public boolean isEnabled() {
        return plugin.getConfig().getBoolean("tebex.enabled", true);
    }

    public boolean isConfigured() {
        String secret = getSecret();
        return secret != null && !secret.isEmpty() && !"change-me".equalsIgnoreCase(secret.trim());
    }

    public String getSecret() {
        String secret = plugin.getConfig().getString("tebex.secret", "");
        return secret == null ? "" : secret.trim();
    }

    public boolean shouldGiveItem() {
        return plugin.getConfig().getBoolean("tebex.give-item", true);
    }

    public String getStoreUrl() {
        return plugin.getConfig().getString("tebex.store-url", "https://store.theapex.gg");
    }

    public void createAsync(UUID targetId, String targetName, double amount, String note, String createdBy,
                            Consumer<TebexGiftCard> onSuccess, Consumer<String> onError) {
        if (!isEnabled()) {
            onError.accept("Tebex gift cards are disabled in config.");
            return;
        }
        if (!isConfigured()) {
            onError.accept("Tebex secret is not configured (tebex.secret).");
            return;
        }
        if (amount <= 0) {
            onError.accept("Amount must be greater than 0.");
            return;
        }

        final String safeNote = note == null || note.trim().isEmpty()
                ? ("Apex gift card for " + targetName)
                : note.trim();
        final String actor = createdBy == null ? "system" : createdBy;

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                JsonObject body = new JsonObject();
                body.addProperty("amount", amount);
                body.addProperty("note", safeNote);

                String response = http("POST", API_BASE, body.toString());
                JsonObject root = new JsonParser().parse(response).getAsJsonObject();
                if (!root.has("data")) {
                    Bukkit.getScheduler().runTask(plugin, () -> onError.accept("Unexpected Tebex response."));
                    return;
                }
                JsonObject data = root.getAsJsonObject("data");
                TebexGiftCard card = parseCard(data, actor, System.currentTimeMillis());
                if (card == null || card.getCode().isEmpty()) {
                    Bukkit.getScheduler().runTask(plugin, () -> onError.accept("Tebex returned no gift card code."));
                    return;
                }

                Bukkit.getScheduler().runTask(plugin, () -> {
                    PlayerData pd = plugin.getPlayerDataManager().getOrLoadData(targetId, targetName);
                    if (pd == null) {
                        onError.accept("Could not load player data for " + targetName + ".");
                        return;
                    }
                    pd.addTebexGiftCard(card);
                    pd.addAwardedBalance(new AwardedBalanceEntry(
                            "Store Credit $" + formatAmount(card.getAmount()),
                            card.getAmount(),
                            card.getCreatedAt(),
                            "tebex-giftcard"));
                    plugin.getPlayerDataManager().saveData(targetId);

                    Player online = Bukkit.getPlayer(targetId);
                    if (online != null && online.isOnline()) {
                        online.sendMessage(ChatUtil.color("&6&lSTORE CREDIT &8» &7You received &a$"
                                + formatAmount(card.getAmount()) + " &7store credit!"));
                        online.sendMessage(ChatUtil.color("&7View your code with &f/giftcard"));
                        if (shouldGiveItem()) {
                            givePaperItem(online, card);
                        }
                    }

                    onSuccess.accept(card);
                });
            } catch (Exception ex) {
                plugin.getLogger().warning("[Tebex] Create gift card failed: " + ex.getMessage());
                Bukkit.getScheduler().runTask(plugin, () ->
                        onError.accept("Tebex API error: " + ex.getMessage()));
            }
        });
    }

    public void voidAsync(UUID targetId, TebexGiftCard card, Consumer<TebexGiftCard> onSuccess, Consumer<String> onError) {
        if (card == null) {
            onError.accept("Gift card not found.");
            return;
        }
        if (!isConfigured()) {
            onError.accept("Tebex secret is not configured (tebex.secret).");
            return;
        }

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                http("DELETE", API_BASE + "/" + card.getId(), null);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    card.setVoided(true);
                    plugin.getPlayerDataManager().saveData(targetId);
                    onSuccess.accept(card);
                });
            } catch (Exception ex) {
                plugin.getLogger().warning("[Tebex] Void gift card failed: " + ex.getMessage());
                Bukkit.getScheduler().runTask(plugin, () ->
                        onError.accept("Tebex API error: " + ex.getMessage()));
            }
        });
    }

    public void refreshRemainingAsync(UUID targetId, TebexGiftCard card, Runnable done) {
        if (card == null || !isConfigured() || card.isVoided()) {
            if (done != null) done.run();
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                String response = http("GET", API_BASE + "/" + card.getId(), null);
                JsonObject root = new JsonParser().parse(response).getAsJsonObject();
                if (root.has("data")) {
                    JsonObject data = root.getAsJsonObject("data");
                    if (data.has("balance") && data.getAsJsonObject("balance").has("remaining")) {
                        double rem = data.getAsJsonObject("balance").get("remaining").getAsDouble();
                        boolean voided = data.has("void") && data.get("void").getAsBoolean();
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            card.setRemaining(rem);
                            if (voided) card.setVoided(true);
                            plugin.getPlayerDataManager().saveData(targetId);
                            if (done != null) done.run();
                        });
                        return;
                    }
                }
            } catch (Exception ex) {
                plugin.getLogger().fine("[Tebex] Refresh failed for card " + card.getId() + ": " + ex.getMessage());
            }
            if (done != null) {
                Bukkit.getScheduler().runTask(plugin, done);
            }
        });
    }

    public void givePaperItem(Player player, TebexGiftCard card) {
        if (player == null || card == null) return;
        ItemStack item = buildPaperItem(card);
        java.util.Map<Integer, ItemStack> overflow = player.getInventory().addItem(item);
        for (ItemStack drop : overflow.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), drop);
        }
    }

    public ItemStack buildPaperItem(TebexGiftCard card) {
        ItemStack token = new ItemStack(Material.PAPER);
        ItemMeta meta = token.getItemMeta();
        meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + "Store Credit ($"
                + formatAmount(card.getAmount()) + ")");
        String date = new SimpleDateFormat("MMM dd, yyyy", Locale.US).format(new Date(card.getCreatedAt()));
        meta.setLore(Arrays.asList(
                "",
                ChatColor.GRAY + "Code: " + ChatColor.WHITE + card.getCode(),
                ChatColor.GRAY + "Value: " + ChatColor.GREEN + "$" + formatAmount(card.getAmount()),
                ChatColor.GRAY + "Issued: " + ChatColor.YELLOW + date,
                "",
                ChatColor.YELLOW + "Redeem at " + getStoreUrl(),
                ChatColor.DARK_GRAY + "Also viewable via /giftcard"
        ));
        token.setItemMeta(meta);
        return token;
    }

    public void sendPlayerCards(Player viewer, PlayerData data, boolean revealCodes) {
        List<TebexGiftCard> cards = data.getTebexGiftCards();
        if (cards == null || cards.isEmpty()) {
            viewer.sendMessage(ChatUtil.color("&6&lSTORE CREDIT &8» &7You have no gift cards."));
            return;
        }

        viewer.sendMessage(ChatUtil.color("&8&m--------------------------------"));
        viewer.sendMessage(ChatUtil.color("&6&lSTORE CREDIT &8» &f" + cards.size() + " card(s)"));
        viewer.sendMessage(ChatUtil.color("&7Redeem at &f" + getStoreUrl()));
        int i = 1;
        for (TebexGiftCard card : cards) {
            String status = card.isVoided() ? "&cVOID" : "&aACTIVE";
            viewer.sendMessage(ChatUtil.color("&e#" + i + " &8» &f$" + formatAmount(card.getAmount())
                    + " &7(remaining &a$" + formatAmount(card.getRemaining()) + "&7) " + status));
            if (revealCodes && !card.isVoided()) {
                viewer.sendMessage(ChatUtil.color("   &7Code: &f" + card.getCode()));
            }
            if (card.getNote() != null && !card.getNote().isEmpty()) {
                viewer.sendMessage(ChatUtil.color("   &8" + card.getNote()));
            }
            i++;
        }
        viewer.sendMessage(ChatUtil.color("&8&m--------------------------------"));
    }

    public TebexGiftCard findCard(PlayerData data, String selector) {
        if (data == null || selector == null) return null;
        List<TebexGiftCard> cards = data.getTebexGiftCards();
        if (cards == null || cards.isEmpty()) return null;
        try {
            int index = Integer.parseInt(selector);
            if (index >= 1 && index <= cards.size()) return cards.get(index - 1);
        } catch (NumberFormatException ignored) {
        }
        try {
            int id = Integer.parseInt(selector);
            for (TebexGiftCard card : cards) {
                if (card.getId() == id) return card;
            }
        } catch (NumberFormatException ignored) {
        }
        for (TebexGiftCard card : cards) {
            if (card.getCode().equalsIgnoreCase(selector)) return card;
        }
        return null;
    }

    public static String formatAmount(double amount) {
        if (Math.abs(amount - Math.rint(amount)) < 0.001D) {
            return String.valueOf((int) Math.rint(amount));
        }
        return String.format(Locale.US, "%.2f", amount);
    }

    private TebexGiftCard parseCard(JsonObject data, String createdBy, long createdAt) {
        if (data == null) return null;
        int id = data.has("id") ? data.get("id").getAsInt() : 0;
        String code = data.has("code") ? data.get("code").getAsString() : "";
        double starting = 0;
        double remaining = 0;
        String currency = "USD";
        if (data.has("balance") && data.get("balance").isJsonObject()) {
            JsonObject bal = data.getAsJsonObject("balance");
            if (bal.has("starting")) starting = bal.get("starting").getAsDouble();
            if (bal.has("remaining")) remaining = bal.get("remaining").getAsDouble();
            if (bal.has("currency")) currency = bal.get("currency").getAsString();
        }
        String note = data.has("note") ? data.get("note").getAsString() : "";
        boolean voided = data.has("void") && data.get("void").getAsBoolean();
        return new TebexGiftCard(id, code, starting, remaining, currency, note, createdAt, createdBy, voided);
    }

    private String http(String method, String urlStr, String jsonBody) throws Exception {
        URL url = new URL(urlStr);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod(method);
        conn.setRequestProperty("X-Tebex-Secret", getSecret());
        conn.setRequestProperty("User-Agent", "ApexCore/1.0");
        conn.setRequestProperty("Accept", "application/json");
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(10000);

        if (jsonBody != null) {
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            byte[] bytes = jsonBody.getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(bytes.length);
            OutputStream os = conn.getOutputStream();
            os.write(bytes);
            os.flush();
            os.close();
        }

        int code = conn.getResponseCode();
        BufferedReader reader = new BufferedReader(new InputStreamReader(
                code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream(),
                StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) {
            sb.append(line);
        }
        reader.close();
        conn.disconnect();

        if (code < 200 || code >= 300) {
            throw new IllegalStateException("HTTP " + code + ": " + sb);
        }
        return sb.toString();
    }

    /** Active (non-void) card count. */
    public static int activeCount(PlayerData data) {
        if (data == null || data.getTebexGiftCards() == null) return 0;
        int n = 0;
        for (TebexGiftCard c : data.getTebexGiftCards()) {
            if (!c.isVoided()) n++;
        }
        return n;
    }

    /** Sum remaining on non-void cards. */
    public static double activeRemainingTotal(PlayerData data) {
        if (data == null || data.getTebexGiftCards() == null) return 0D;
        double sum = 0D;
        for (TebexGiftCard c : data.getTebexGiftCards()) {
            if (!c.isVoided()) sum += c.getRemaining();
        }
        return sum;
    }

    @SuppressWarnings("deprecation")
    public static OfflinePlayer resolveOffline(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) return online;
        return Bukkit.getOfflinePlayer(name);
    }
}
