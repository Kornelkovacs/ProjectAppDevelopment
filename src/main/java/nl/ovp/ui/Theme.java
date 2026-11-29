package nl.ovp.ui;

import java.awt.Color;
import java.awt.Font;
import java.util.Map;

import javax.swing.UIManager;
import javax.swing.UnsupportedLookAndFeelException;

/**
 * Colours and fonts of the application: a green, purple and blue scheme on top of
 * Swing's built-in Nimbus look and feel (no extra dependency).
 * <p>
 * Two palettes are kept apart on purpose. The interface colours (green, purple,
 * blue) are for panels, headers and buttons. The series colours of the charts follow
 * the animal, never its position in a list, and were checked for colour-blind
 * readers with an OKLab colour-difference validator (all pairs, light background:
 * worst colour-blind difference 17, worst normal-vision difference 25, both above the
 * usual floors of 8 and 15). Horses and wolves have less than 3:1 contrast against
 * white, so every chart also names its series in the legend.
 */
final class Theme {

    // --- Interface colours ---
    static final Color GREEN = new Color(0x1F5C3A);
    static final Color GREEN_MID = new Color(0x2E7D4F);
    static final Color GREEN_TINT = new Color(0xDCEBE0);
    static final Color GREEN_BACKGROUND = new Color(0xF1F6F2);
    static final Color PURPLE = new Color(0x4B2E83);
    static final Color PURPLE_TINT = new Color(0xEFE8F8);
    static final Color BLUE = new Color(0x2B6CB0);
    static final Color BLUE_TINT = new Color(0xE4EEF9);
    static final Color TEXT = new Color(0x1E1E24);
    static final Color TEXT_MUTED = new Color(0x6B6B75);

    // --- Chart colours ---
    static final Color CHART_SURFACE = Color.WHITE;
    static final Color CHART_GRID = new Color(0xE6E6EA);
    static final Color CHART_AXIS = new Color(0x55555F);
    static final Color CHART_BAND = new Color(0x4B, 0x2E, 0x83, 28);

    /** Series colour per animal (colour follows the entity). */
    private static final Map<String, Color> SERIES = Map.of(
        "Cattle", new Color(0x8E3FC0),  // purple
        "Horses", new Color(0x40A7F5),  // blue
        "Deer", new Color(0x0A7A32),    // green
        "Wolves", new Color(0xE0A000)   // amber
    );
    /** For series that are not an animal (temperature, grass height, ...), in fixed order. */
    private static final Color[] OTHER_SERIES = {
        new Color(0x2F86E0), new Color(0x8E3FC0), new Color(0x0A7A32)
    };

    static final Font TITLE_FONT = new Font(Font.SANS_SERIF, Font.BOLD, 14);
    static final Font LABEL_FONT = new Font(Font.SANS_SERIF, Font.PLAIN, 12);
    static final Font SMALL_FONT = new Font(Font.SANS_SERIF, Font.PLAIN, 11);
    static final Font MONO_FONT = new Font(Font.MONOSPACED, Font.PLAIN, 12);

    private Theme() {
    }

    /** Colour of a series: by animal if {@code entity} is one, else the {@code otherIndex}-th other colour. */
    static Color seriesColor(String entity, int otherIndex) {
        Color c = SERIES.get(entity);
        return c != null ? c : OTHER_SERIES[Math.floorMod(otherIndex, OTHER_SERIES.length)];
    }

    /**
     * Switches to Nimbus with the green / purple / blue scheme. Call once, on the
     * Event Dispatch Thread, before the first window is created. If Nimbus is not
     * available the platform look and feel stays, and only the custom-painted parts
     * (chart, section headers) carry the scheme.
     */
    static void install() {
        UIManager.put("control", GREEN_BACKGROUND);
        UIManager.put("nimbusBase", PURPLE);
        UIManager.put("nimbusBlueGrey", new Color(0x9DB5A6));
        UIManager.put("nimbusFocus", BLUE);
        UIManager.put("nimbusSelectionBackground", BLUE);
        UIManager.put("nimbusSelectedText", Color.WHITE);
        UIManager.put("nimbusLightBackground", Color.WHITE);
        UIManager.put("nimbusOrange", GREEN_MID);
        UIManager.put("text", TEXT);
        UIManager.put("info", new Color(0xFBFBF7));
        try {
            UIManager.setLookAndFeel("javax.swing.plaf.nimbus.NimbusLookAndFeel");
        } catch (ClassNotFoundException | InstantiationException | IllegalAccessException
                 | UnsupportedLookAndFeelException e) {
            // Keep the default look and feel; the application works the same.
        }
    }
}
