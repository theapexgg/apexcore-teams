package gg.theapex.core.managers;

import org.bukkit.configuration.ConfigurationSection;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/** Config-backed #1 / #2 / #3 payout tables for standard KoTH and Citadel. */
public final class KothRewards {

    public enum Mode { SNOW, END, DINOSAUR, MESA, CITADEL, CLASH }

    private static final String[] KEY_TYPE_CYCLE = {"koth", "conquest", "event", "basic", "rare"};

    public static final class Tier {
        private double money;
        private int minKeys;
        private int maxKeys;
        private double clanPoints;
        private String keyType;

        public Tier(double money, int minKeys, int maxKeys, double clanPoints, String keyType) {
            this.money = money;
            this.minKeys = minKeys;
            this.maxKeys = maxKeys;
            this.clanPoints = clanPoints;
            this.keyType = keyType == null ? "koth" : keyType;
        }

        public Tier copy() {
            return new Tier(money, minKeys, maxKeys, clanPoints, keyType);
        }

        public static Tier load(ConfigurationSection section, Tier fallback) {
            if (section == null) return fallback.copy();
            Tier t = fallback.copy();
            t.money = section.getDouble("money", fallback.money);
            t.minKeys = section.getInt("min-keys", fallback.minKeys);
            t.maxKeys = section.getInt("max-keys", fallback.maxKeys);
            t.clanPoints = section.getDouble("clan-points", fallback.clanPoints);
            t.keyType = section.getString("key-type", fallback.keyType);
            if (t.keyType == null || t.keyType.trim().isEmpty()) t.keyType = fallback.keyType;
            t.normalizeKeys();
            return t;
        }

        public Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("money", money);
            map.put("min-keys", minKeys);
            map.put("max-keys", maxKeys);
            map.put("clan-points", clanPoints);
            map.put("key-type", keyType);
            return map;
        }

        public void normalizeKeys() {
            if (minKeys < 0) minKeys = 0;
            if (maxKeys < minKeys) maxKeys = minKeys;
        }

        public int rollKeyCount() {
            if (maxKeys <= minKeys) return minKeys;
            return minKeys + ThreadLocalRandom.current().nextInt(maxKeys - minKeys + 1);
        }

        public String keysLabel() {
            if (minKeys == maxKeys) return minKeys + " Key" + (minKeys == 1 ? "" : "s");
            return minKeys + "-" + maxKeys + " Keys";
        }

        public String formatShort() {
            StringBuilder sb = new StringBuilder();
            sb.append("$").append(String.format(Locale.US, "%,.0f", money));
            sb.append(" + ").append(keysLabel());
            if (clanPoints > 0) sb.append(" + ").append((int) clanPoints).append(" Pts");
            return sb.toString();
        }

        public void adjustMoney(double delta) {
            money = Math.max(0, money + delta);
        }

        public void adjustMinKeys(int delta) {
            minKeys = Math.max(0, minKeys + delta);
            if (maxKeys < minKeys) maxKeys = minKeys;
        }

        public void adjustMaxKeys(int delta) {
            maxKeys = Math.max(0, maxKeys + delta);
            if (maxKeys < minKeys) minKeys = maxKeys;
        }

        public void adjustClanPoints(double delta) {
            clanPoints = Math.max(0, clanPoints + delta);
        }

        public void cycleKeyType() {
            int idx = 0;
            for (int i = 0; i < KEY_TYPE_CYCLE.length; i++) {
                if (KEY_TYPE_CYCLE[i].equalsIgnoreCase(keyType)) {
                    idx = (i + 1) % KEY_TYPE_CYCLE.length;
                    break;
                }
            }
            keyType = KEY_TYPE_CYCLE[idx];
        }

        public double getMoney() { return money; }
        public int getMinKeys() { return minKeys; }
        public int getMaxKeys() { return maxKeys; }
        public double getClanPoints() { return clanPoints; }
        public String getKeyType() { return keyType; }
    }

    public static final class Set {
        private Tier first;
        private Tier second;
        private Tier third;

        public Set(Tier first, Tier second, Tier third) {
            this.first = first;
            this.second = second;
            this.third = third;
        }

        public Set copy() {
            return new Set(first.copy(), second.copy(), third.copy());
        }

        public static Set defaultsSnow(double firstMoney) {
            double first = firstMoney > 0 ? firstMoney : 4000;
            return new Set(
                    new Tier(first, 2, 2, 500, "koth"),
                    new Tier(Math.round(first * 0.45), 1, 1, 200, "koth"),
                    new Tier(Math.round(first * 0.22), 1, 1, 100, "koth")
            );
        }

        public static Set defaultsEnd(double firstMoney) {
            double first = firstMoney > 0 ? firstMoney : 4500;
            return new Set(
                    new Tier(first, 4, 4, 500, "koth"),
                    new Tier(Math.round(first * 0.67), 2, 2, 200, "koth"),
                    new Tier(Math.round(first * 0.20), 1, 1, 100, "koth")
            );
        }

        public static Set defaultsDinosaur(double firstMoney) {
            double first = firstMoney > 0 ? firstMoney : 7000;
            return new Set(
                    new Tier(first, 3, 3, 1000, "koth"),
                    new Tier(Math.round(first * 0.43), 2, 2, 400, "koth"),
                    new Tier(Math.round(first * 0.21), 1, 1, 200, "koth")
            );
        }

        /** Same live table as Dinosaur KoTH ($4500 / $2000 / $1000). */
        public static Set defaultsMesa() {
            return new Set(
                    new Tier(4500, 2, 3, 1000, "koth"),
                    new Tier(2000, 1, 2, 400, "koth"),
                    new Tier(1000, 1, 1, 200, "koth")
            );
        }

        public static Set defaultsCitadel() {
            return new Set(
                    new Tier(15000, 5, 6, 5000, "conquest"),
                    new Tier(7500, 3, 3, 2000, "conquest"),
                    new Tier(4000, 2, 2, 1000, "conquest")
            );
        }

        public static Set defaultsClash() {
            return new Set(
                    new Tier(1200, 1, 1, 300, "event"),
                    new Tier(500, 0, 1, 120, "event"),
                    new Tier(250, 0, 0, 60, "event")
            );
        }

        public static Set load(ConfigurationSection section, Set fallback) {
            if (section == null) return fallback.copy();
            return new Set(
                    Tier.load(section.getConfigurationSection("first"), fallback.first),
                    Tier.load(section.getConfigurationSection("second"), fallback.second),
                    Tier.load(section.getConfigurationSection("third"), fallback.third)
            );
        }

        public void saveTo(ConfigurationSection section) {
            if (section == null) return;
            section.set("first", first.toMap());
            section.set("second", second.toMap());
            section.set("third", third.toMap());
        }

        public Tier tier(int rank) {
            if (rank == 1) return second;
            if (rank == 2) return third;
            return first;
        }

        public String formatBroadcastLine() {
            return "#1 " + first.formatShort()
                    + "  ·  #2 " + second.formatShort()
                    + "  ·  #3 " + third.formatShort();
        }

        public Tier getFirst() { return first; }
        public Tier getSecond() { return second; }
        public Tier getThird() { return third; }
    }

    private KothRewards() {}
}
