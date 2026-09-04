package gg.theapex.core.managers;

import gg.theapex.core.events.KothEvent;

import java.util.Locale;

/**
 * Which capture zone / display name to use for a {@link KothEvent}.
 * <ul>
 *   <li>{@link #SNOW} — standard KoTH hill ({@code koth.region}); config alias {@code colosseum}</li>
 *   <li>{@link #END} — second standard hill ({@code koth.end-region})</li>
 *   <li>{@link #DINOSAUR} — third standard hill ({@code koth.dinosaur-region}) with GUI teleport</li>
 *   <li>{@link #MESA} — fourth standard hill ({@code koth.mesa-region}) with GUI teleport</li>
 *   <li>Citadel uses {@link KothEvent.KothType#CITADEL} only (single-zone hold, no hill)</li>
 * </ul>
 */
public enum KothHill {
    SNOW,
    END,
    DINOSAUR,
    MESA;

    public static KothHill fromConfig(String raw) {
        if (raw == null) return SNOW;
        String n = raw.trim().toLowerCase(Locale.ROOT).replace("-", "").replace("_", "").replace(" ", "");
        if (n.isEmpty()) return SNOW;
        switch (n) {
            case "end":
            case "endkoth":
            case "endhill":
                return END;
            case "dinosaur":
            case "dino":
            case "dinosaurkoth":
            case "dinokoth":
                return DINOSAUR;
            case "mesa":
            case "mesakoth":
            case "mesahill":
                return MESA;
            case "snow":
            case "snowkoth":
            case "colosseum":
            case "colosseumkoth":
            case "koth":
            case "standard":
            default:
                return SNOW;
        }
    }

    public String scheduleTag() {
        if (this == END) return "&b[End KoTH]";
        if (this == DINOSAUR) return "&2[Dinosaur KoTH]";
        if (this == MESA) return "&c[Mesa KoTH]";
        return "&e[Colosseum KoTH]";
    }
}
