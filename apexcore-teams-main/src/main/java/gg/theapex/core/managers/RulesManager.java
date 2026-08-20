package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Loads player-facing network rules from rules.yml.
 */
public class RulesManager {

    public static final class RuleSection {
        private final String id;
        private final String title;
        private final Material icon;
        private final short iconData;
        private final String summary;
        private final String punishmentCategory;
        private final List<String> lines;

        public RuleSection(String id, String title, Material icon, short iconData,
                           String summary, String punishmentCategory, List<String> lines) {
            this.id = id;
            this.title = title;
            this.icon = icon;
            this.iconData = iconData;
            this.summary = summary;
            this.punishmentCategory = punishmentCategory;
            this.lines = lines;
        }

        public String getId() { return id; }
        public String getTitle() { return title; }
        public Material getIcon() { return icon; }
        public short getIconData() { return iconData; }
        public String getSummary() { return summary; }
        public String getPunishmentCategory() { return punishmentCategory; }
        public List<String> getLines() { return lines; }
    }

    private final ApexCore plugin;
    private final Map<String, RuleSection> sections = new LinkedHashMap<>();
    private String hubTitle = "&8▎ &c&lNETWORK RULES &8▎ &7The APEX";
    private int linesPerPage = 7;

    public RulesManager(ApexCore plugin) {
        this.plugin = plugin;
        load();
    }

    public void load() {
        File file = new File(plugin.getDataFolder(), "rules.yml");
        if (!file.exists()) {
            if (plugin.getResource("rules.yml") != null) {
                plugin.saveResource("rules.yml", false);
            }
        }

        sections.clear();
        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);

        hubTitle = config.getString("hub-title", hubTitle);
        linesPerPage = Math.max(1, config.getInt("lines-per-page", 7));

        ConfigurationSection root = config.getConfigurationSection("sections");
        if (root == null) return;

        for (String id : root.getKeys(false)) {
            String path = "sections." + id;
            String title = config.getString(path + ".title", id);
            String materialName = config.getString(path + ".icon", "PAPER");
            Material icon = Material.PAPER;
            try {
                icon = Material.valueOf(materialName.toUpperCase());
            } catch (IllegalArgumentException ignored) {
                plugin.getLogger().warning("[RulesManager] Unknown icon material for section " + id + ": " + materialName);
            }
            short iconData = (short) config.getInt(path + ".icon-data", 0);
            String summary = config.getString(path + ".summary", "");
            String punishmentCategory = config.getString(path + ".punishment-category", "");
            List<String> lines = new ArrayList<>(config.getStringList(path + ".lines"));
            sections.put(id.toLowerCase(), new RuleSection(
                    id.toLowerCase(), title, icon, iconData, summary, punishmentCategory, lines));
        }
    }

    public void reload() {
        load();
    }

    public String getHubTitle() {
        return hubTitle;
    }

    public int getLinesPerPage() {
        return linesPerPage;
    }

    public List<RuleSection> getSections() {
        return Collections.unmodifiableList(new ArrayList<>(sections.values()));
    }

    public RuleSection getSection(String id) {
        if (id == null) return null;
        return sections.get(id.toLowerCase());
    }

    public int getPageCount(RuleSection section) {
        if (section == null || section.getLines().isEmpty()) return 1;
        return (int) Math.ceil((double) section.getLines().size() / linesPerPage);
    }

    public List<String> getPageLines(RuleSection section, int page) {
        if (section == null) return Collections.emptyList();
        List<String> all = section.getLines();
        if (all.isEmpty()) return Collections.emptyList();
        int maxPage = getPageCount(section) - 1;
        int safePage = Math.max(0, Math.min(page, maxPage));
        int start = safePage * linesPerPage;
        int end = Math.min(start + linesPerPage, all.size());
        return new ArrayList<>(all.subList(start, end));
    }
}
