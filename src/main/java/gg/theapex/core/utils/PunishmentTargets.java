package gg.theapex.core.utils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/** Matches NetworkCore {@code TargetKeyFactory} so IP blacklists share one key. */
public final class PunishmentTargets {

    private static final Pattern SIMPLE_IPV4 = Pattern.compile("^\\d{1,3}(\\.\\d{1,3}){3}$");

    private PunishmentTargets() {
    }

    public static boolean isIp(String input) {
        if (input == null) return false;
        String value = input.trim();
        return SIMPLE_IPV4.matcher(value).matches() || value.contains(":");
    }

    public static String normalizeIp(String ip) {
        return ip == null ? "" : ip.trim().toLowerCase(Locale.ROOT);
    }

    public static String ipKey(String ip) {
        return "ip:" + sha256(normalizeIp(ip));
    }

    public static UUID ipPlaceholderId(String ip) {
        return UUID.nameUUIDFromBytes(("apex-ip:" + normalizeIp(ip)).getBytes(StandardCharsets.UTF_8));
    }

    private static String sha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (int i = 0; i < hash.length; i++) {
                hex.append(String.format("%02x", hash[i] & 0xff));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available.", exception);
        }
    }
}
