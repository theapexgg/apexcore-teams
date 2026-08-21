package gg.theapex.core.utils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * GUI lore and item title typography — matches {@link ApexTypography} hierarchy in chest menus.
 *
 * <p>Uses ASCII only ({@code >}, {@code -}, {@code ·}) so 1.8 clients do not box or garble Unicode.
 */
public final class GuiTypography {

  public static final String DIV       = "&8&m--------------------";
  public static final String DIV_LONG  = "&8&m------------------------";

  public static final String TITLE     = "&6&l";
  public static final String SUBTITLE   = "&7";
  public static final String MUTED      = "&8";
  public static final String VALUE      = "&f";
  public static final String ACCENT     = "&6";
  public static final String HIGHLIGHT  = "&e";

  private GuiTypography() {}

  public static String title(String rawAmpersand) {
    return TITLE + rawAmpersand;
  }

  public static String menuTitle(String rawAmpersand) {
    return "&8&l" + rawAmpersand;
  }

  /** Standard lore row: {@code &8> &7Label &8· &fValue}. */
  public static String row(String label, String valueAmpersand) {
    return MUTED + "> " + SUBTITLE + label + ApexTypography.SEP_META + VALUE + valueAmpersand;
  }

  /** Highlighted stat row (active filter / sorted column). */
  public static String rowHighlight(String label, String valueAmpersand) {
    return MUTED + "> " + HIGHLIGHT + label + ApexTypography.SEP_META + ACCENT + "&l" + valueAmpersand;
  }

  public static String bullet(String textAmpersand) {
    return MUTED + "- " + SUBTITLE + textAmpersand;
  }

  public static String section(String nameAmpersand) {
    return ACCENT + nameAmpersand;
  }

  public static String note(String textAmpersand) {
    return MUTED + "> " + SUBTITLE + textAmpersand;
  }

  public static String indent(String textAmpersand) {
    return "  " + ChatUtil.color(textAmpersand);
  }

  public static List<String> frame(String... bodyLines) {
    List<String> out = new ArrayList<String>();
    out.add(DIV);
    if (bodyLines != null) {
      for (String line : bodyLines) {
        if (line == null) {
          out.add("");
        } else {
          out.add(line);
        }
      }
    }
    out.add(DIV);
    return colorAll(out);
  }

  public static List<String> colorAll(List<String> raw) {
    List<String> out = new ArrayList<String>(raw.size());
    for (String line : raw) {
      out.add(line == null || line.isEmpty() ? "" : ChatUtil.color(line));
    }
    return out;
  }

  public static List<String> colorAll(String... raw) {
    return colorAll(Arrays.asList(raw));
  }
}
