package gg.theapex.core.utils;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.MoneyPouchManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Premium money pouch reveal: short intro shuffle, then one digit locks in at a time
 * from right to left (classic §k peel), ending on a bold green payout title.
 */
public final class MoneyPouchRevealUtil {

    private static final String REVEALED_COLOR = ChatColor.WHITE + "" + ChatColor.BOLD;
    private static final String HIDDEN_COLOR = ChatColor.DARK_GRAY + "" + ChatColor.MAGIC;

    private MoneyPouchRevealUtil() {}

    public static void play(ApexCore plugin, Player player, double amount,
                            MoneyPouchManager.Tier tier, Runnable onComplete) {
        if (player == null || !player.isOnline()) {
            if (onComplete != null) onComplete.run();
            return;
        }

        AnimationConfig config = AnimationConfig.from(plugin);
        List<RevealFrame> frames = buildFrames(amount, config);
        runFrame(plugin, player, frames, 0, config, onComplete);
    }

    private static void runFrame(ApexCore plugin, Player player, List<RevealFrame> frames,
                                 int index, AnimationConfig config, Runnable onComplete) {
        if (!player.isOnline()) {
            if (onComplete != null) onComplete.run();
            return;
        }

        if (index >= frames.size()) {
            if (onComplete != null) onComplete.run();
            return;
        }

        RevealFrame frame = frames.get(index);
        TitleUtils.sendTitle(
                player,
                frame.title,
                null,
                config.fadeInTicks,
                frame.titleStay,
                config.fadeOutTicks
        );

        if (frame.sound != null) {
            player.playSound(player.getLocation(), frame.sound, frame.volume, frame.pitch);
        }
        if (frame.finalFrame) {
            playFinalSound(plugin, player);
        }

        boolean last = index == frames.size() - 1;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (last) {
                if (onComplete != null) onComplete.run();
            } else {
                runFrame(plugin, player, frames, index + 1, config, onComplete);
            }
        }, frame.delayTicks);
    }

    private static List<RevealFrame> buildFrames(double amount, AnimationConfig config) {
        long whole = Math.max(0L, Math.round(amount));
        String digitsOnly = Long.toString(whole);
        int digitCount = digitsOnly.length();

        List<RevealFrame> frames = new ArrayList<>();

        // ── Short intro: fully hidden amount (no $ yet — classic factions style) ──
        frames.add(new RevealFrame(
                buildHiddenTitle(digitsOnly),
                config.introHoldTicks,
                config.titleStayTicks,
                Sound.NOTE_BASS,
                0.4f, 0.5f,
                false
        ));

        for (int i = 0; i < config.introShuffleFrames; i++) {
            frames.add(new RevealFrame(
                    buildHiddenTitle(digitsOnly),
                    config.introShuffleDelay,
                    config.titleStayTicks,
                    Sound.NOTE_PLING,
                    0.3f, 0.85f + (i * 0.05f),
                    false
            ));
        }

        // ── Digit-by-digit: tension tick → lock in one digit → hold ──
        for (int revealed = 1; revealed <= digitCount; revealed++) {
            boolean lastDigit = revealed == digitCount;

            if (config.preDigitTensionTicks > 0) {
                frames.add(new RevealFrame(
                        buildPartialTitle(digitsOnly, revealed - 1),
                        config.preDigitTensionTicks,
                        config.titleStayTicks,
                        Sound.ORB_PICKUP,
                        0.25f, 0.95f + (revealed * 0.04f),
                        false
                ));
            }

            if (lastDigit && digitCount > 1 && config.preFinalPauseTicks > 0) {
                frames.add(new RevealFrame(
                        buildPartialTitle(digitsOnly, revealed - 1),
                        config.preFinalPauseTicks,
                        config.titleStayTicks + 6,
                        Sound.NOTE_PLING,
                        0.45f, 1.5f,
                        false
                ));
            }

            // The reveal snap — one new digit visible
            frames.add(new RevealFrame(
                    buildPartialTitle(digitsOnly, revealed),
                    config.digitRevealSnapTicks,
                    config.titleStayTicks + 4,
                    Sound.NOTE_STICKS,
                    0.6f, 1.0f + (revealed * 0.06f),
                    false
            ));

            // Hold the locked-in digits so the player reads the number
            if (config.digitRevealHoldTicks > 0 && !lastDigit) {
                frames.add(new RevealFrame(
                        buildPartialTitle(digitsOnly, revealed),
                        config.digitRevealHoldTicks,
                        config.titleStayTicks + 8,
                        null,
                        0f, 0f,
                        false
                ));
            }
        }

        // ── Celebration: formatted $ amount (separate from last digit peel) ──
        frames.add(new RevealFrame(
                ChatColor.GREEN + ChatColor.BOLD.toString() + "$"
                        + String.format(Locale.US, "%,d", whole),
                config.finalPauseTicks,
                config.titleStayTicks + 16,
                null,
                0f, 0f,
                true
        ));

        return frames;
    }

    /** Fully obfuscated — §k50000 */
    private static String buildHiddenTitle(String digitsOnly) {
        return HIDDEN_COLOR + digitsOnly;
    }

    /**
     * Classic peel: §k5000§r§f§l0 → §k500§r§f§l00 → …
     * Revealed suffix uses bold white; hidden left stays obfuscated.
     */
    private static String buildPartialTitle(String digitsOnly, int revealedCount) {
        if (revealedCount <= 0) {
            return buildHiddenTitle(digitsOnly);
        }
        int hiddenLen = digitsOnly.length() - revealedCount;
        String hidden = digitsOnly.substring(0, hiddenLen);
        String revealedPart = formatRevealSuffix(digitsOnly.substring(hiddenLen));
        if (hiddenLen == 0) {
            return REVEALED_COLOR + revealedPart;
        }
        return HIDDEN_COLOR + hidden + ChatColor.RESET + REVEALED_COLOR + revealedPart;
    }

    private static String formatRevealSuffix(String suffix) {
        if (suffix.length() <= 3) {
            return suffix;
        }
        int commaPos = suffix.length() - 3;
        return suffix.substring(0, commaPos) + "," + suffix.substring(commaPos);
    }

    private static void playFinalSound(ApexCore plugin, Player player) {
        String soundName = plugin.getConfig().getString("money-pouches.sound", "LEVEL_UP");
        float volume = (float) plugin.getConfig().getDouble("money-pouches.sound-volume", 1.0);
        float pitch = (float) plugin.getConfig().getDouble("money-pouches.sound-pitch", 1.0);
        try {
            Sound sound = Sound.valueOf(soundName.toUpperCase(Locale.ROOT));
            player.playSound(player.getLocation(), sound, volume, pitch);
        } catch (IllegalArgumentException ignored) {
            player.playSound(player.getLocation(), Sound.LEVEL_UP, volume, pitch);
        }
    }

    public static void sendOpenerMessage(ApexCore plugin, Player player, double amount) {
        String template = plugin.getConfig().getString(
                "money-pouches.chat-message", "&aYou received &l$%amount%&a!");
        player.sendMessage(ChatUtil.color(applyAmount(template, amount)));
    }

    public static void broadcastOpen(ApexCore plugin, MoneyPouchManager.Tier tier,
                                     String playerName, double amount) {
        if (tier == null || !tier.isBroadcast()) {
            return;
        }

        String message = applyPlaceholders(tier.getBroadcastMessage(), playerName, amount, tier);
        if (message == null || message.trim().isEmpty()) {
            return;
        }

        if (tier.isBroadcastFramed()) {
            BroadcastUtil.frame("&6&lLarge Money Pouch", message);
        } else {
            BroadcastUtil.inlineChannel("MONEY POUCH", stripMoneyPouchChannelPrefix(message));
        }
    }

    private static String applyPlaceholders(String template, String playerName, double amount,
                                            MoneyPouchManager.Tier tier) {
        if (template == null) return "";
        String formattedAmount = String.format(Locale.US, "%,.0f", amount);
        return template
                .replace("%player%", playerName)
                .replace("%amount%", formattedAmount)
                .replace("%tier%", ChatColor.stripColor(ChatUtil.color(tier.getDisplayName())));
    }

    /**
     * Live configs may still start with {@code MONEY POUCH »}. Drop that so the
     * channel tag from {@link BroadcastUtil#inlineChannel} is the only prefix.
     */
    private static String stripMoneyPouchChannelPrefix(String message) {
        if (message == null) return "";
        return message.trim().replaceFirst(
                "(?i)^(?:&[0-9a-fk-or])*\\s*MONEY[ _]?POUCH\\s*(?:&[0-9a-fk-or])*\\s*»\\s*",
                "");
    }

    private static String applyAmount(String template, double amount) {
        if (template == null) return "";
        return template.replace("%amount%", String.format(Locale.US, "%,.0f", amount));
    }

    private static final class AnimationConfig {
        final int introHoldTicks;
        final int introShuffleFrames;
        final int introShuffleDelay;
        final int preDigitTensionTicks;
        final int digitRevealSnapTicks;
        final int digitRevealHoldTicks;
        final int preFinalPauseTicks;
        final int finalPauseTicks;
        final int titleStayTicks;
        final int fadeInTicks;
        final int fadeOutTicks;

        AnimationConfig(int introHoldTicks, int introShuffleFrames, int introShuffleDelay,
                        int preDigitTensionTicks, int digitRevealSnapTicks, int digitRevealHoldTicks,
                        int preFinalPauseTicks, int finalPauseTicks,
                        int titleStayTicks, int fadeInTicks, int fadeOutTicks) {
            this.introHoldTicks = introHoldTicks;
            this.introShuffleFrames = introShuffleFrames;
            this.introShuffleDelay = introShuffleDelay;
            this.preDigitTensionTicks = preDigitTensionTicks;
            this.digitRevealSnapTicks = digitRevealSnapTicks;
            this.digitRevealHoldTicks = digitRevealHoldTicks;
            this.preFinalPauseTicks = preFinalPauseTicks;
            this.finalPauseTicks = finalPauseTicks;
            this.titleStayTicks = titleStayTicks;
            this.fadeInTicks = fadeInTicks;
            this.fadeOutTicks = fadeOutTicks;
        }

        static AnimationConfig from(ApexCore plugin) {
            String base = "money-pouches.animation.";
            return new AnimationConfig(
                    Math.max(4, plugin.getConfig().getInt(base + "intro-hold-ticks", 12)),
                    Math.max(0, plugin.getConfig().getInt(base + "intro-shuffle-frames", 5)),
                    Math.max(2, plugin.getConfig().getInt(base + "intro-shuffle-tick-delay", 3)),
                    Math.max(0, plugin.getConfig().getInt(base + "pre-digit-tension-ticks", 5)),
                    Math.max(4, plugin.getConfig().getInt(base + "digit-reveal-snap-ticks", 8)),
                    Math.max(0, plugin.getConfig().getInt(base + "digit-reveal-hold-ticks", 14)),
                    Math.max(0, plugin.getConfig().getInt(base + "pre-final-pause-ticks", 14)),
                    Math.max(8, plugin.getConfig().getInt(base + "final-pause-ticks", 22)),
                    Math.max(8, plugin.getConfig().getInt(base + "title-stay-ticks", 36)),
                    Math.max(0, plugin.getConfig().getInt(base + "title-fade-in-ticks", 3)),
                    Math.max(2, plugin.getConfig().getInt(base + "title-fade-out-ticks", 6))
            );
        }
    }

    private static final class RevealFrame {
        final String title;
        final int delayTicks;
        final int titleStay;
        final Sound sound;
        final float volume;
        final float pitch;
        final boolean finalFrame;

        RevealFrame(String title, int delayTicks, int titleStay, Sound sound,
                    float volume, float pitch, boolean finalFrame) {
            this.title = title;
            this.delayTicks = delayTicks;
            this.titleStay = titleStay;
            this.sound = sound;
            this.volume = volume;
            this.pitch = pitch;
            this.finalFrame = finalFrame;
        }
    }
}
