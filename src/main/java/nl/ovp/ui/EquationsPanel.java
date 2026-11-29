package nl.ovp.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;

import nl.ovp.model.GrassModel;
import nl.ovp.model.ModelParameters;
import nl.ovp.model.ModelRegistry;
import nl.ovp.model.ParameterGroup;
import nl.ovp.model.PopulationModel;
import nl.ovp.model.Species;

/**
 * Shows the equations of every registered model ({@link PopulationModel#equations()})
 * and of the grass growth potential ({@link GrassModel#equations()}). The model in use
 * is highlighted, the others are dimmed. Under the model in use, short notes say which
 * terms are active with the current settings (e.g. no wolves released means the
 * predation terms are zero; no warming means every climate factor is 1).
 */
final class EquationsPanel extends JPanel {

    private static final Color DIM = new Color(0x9A9AA6);

    private final List<PopulationModel> models = ModelRegistry.all();
    private final List<Card> cards = new ArrayList<>();
    private final Card grassCard;

    /** One model's equations. */
    private static final class Card extends JPanel {
        final JLabel title = new JLabel();
        final JTextArea text = new JTextArea();
        final JLabel notes = new JLabel();

        Card(String name, String equations) {
            super(new BorderLayout(0, 4));
            title.setText(name);
            title.setFont(title.getFont().deriveFont(Font.BOLD));
            text.setText(equations);
            text.setEditable(false);
            text.setFont(Theme.MONO_FONT);
            text.setOpaque(false);
            text.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 0));
            notes.setFont(Theme.SMALL_FONT);
            add(title, BorderLayout.NORTH);
            add(text, BorderLayout.CENTER);
            add(notes, BorderLayout.SOUTH);
            setAlignmentX(Component.LEFT_ALIGNMENT);
        }

        void setActive(boolean active, String noteHtml) {
            setOpaque(active);
            setBackground(Theme.PURPLE_TINT);
            setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 4, 0, 0, active ? Theme.PURPLE : new Color(0xDDDDE3)),
                BorderFactory.createEmptyBorder(6, 10, 6, 10)));
            title.setForeground(active ? Theme.PURPLE : DIM);
            text.setForeground(active ? Theme.TEXT : DIM);
            notes.setText(noteHtml == null ? "" : noteHtml);
            notes.setVisible(noteHtml != null);
        }
    }

    EquationsPanel() {
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBackground(Color.WHITE);
        setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        for (PopulationModel m : models) {
            Card card = new Card(m.name(), m.equations());
            cards.add(card);
            add(card);
            add(Box.createVerticalStrut(6));
        }
        grassCard = new Card("Grass growth potential (project brief, Appendix 3) — used through ΔT", GrassModel.equations());
        add(grassCard);
    }

    /** Highlights {@code selected} and writes the notes for the current parameters. */
    void update(PopulationModel selected, ModelParameters p) {
        for (int i = 0; i < models.size(); i++) {
            boolean active = models.get(i) == selected;
            cards.get(i).setActive(active, active ? notes(selected, p) : null);
        }
        boolean climate = selected.parameterGroups().contains(ParameterGroup.CLIMATE);
        grassCard.setActive(climate, climate ? grassNotes(selected, p) : null);
        revalidate();
        repaint();
        Card active = cards.get(models.indexOf(selected));
        javax.swing.SwingUtilities.invokeLater(() -> scrollRectToVisible(active.getBounds()));
    }

    static String notes(PopulationModel m, ModelParameters p) {
        List<String> lines = new ArrayList<>();
        var groups = m.parameterGroups();
        if (groups.contains(ParameterGroup.WOLVES)) {
            lines.add(p.initialWolves == 0
                ? "W = 0 wolves released: kills_i = 0 and dW/dt = 0, so this run equals the competition model."
                : String.format(Locale.ROOT, "W(0) = %.0f wolves: the predation terms kills_i are active.", p.initialWolves));
        }
        if (groups.contains(ParameterGroup.CLIMATE)) {
            if (p.deltaT == 0) {
                lines.add("ΔT = 0: today's climate, every climate factor max(0, 1 + s_i ΔT) = 1"
                    + (groups.contains(ParameterGroup.CARRYING_CAPACITY) ? " and grassFactor = 1, so K_i' = K_i." : "."));
            } else {
                StringBuilder sb = new StringBuilder(String.format(Locale.ROOT, "ΔT = %+.1f °C: climate factor", p.deltaT));
                for (Species s : Species.values()) {
                    double c = Math.max(0, 1 + p.climateSensitivity[s.ordinal()] * p.deltaT);
                    sb.append(String.format(Locale.ROOT, " %s %.2f", ParameterPanel.plural(s), c));
                }
                if (groups.contains(ParameterGroup.CARRYING_CAPACITY)) {
                    sb.append(String.format(Locale.ROOT, "; grassFactor = %.3f", GrassModel.grassFactor(p, p.deltaT)));
                }
                lines.add(sb.append('.').toString());
            }
        }
        if (groups.contains(ParameterGroup.GRAZING)) {
            lines.add(String.format(Locale.ROOT, "Grazing area %,.0f ha: grass capacity K = %,.0f t, half-saturation G_h = %,.0f t.",
                p.grazingAreaHa, p.grassCapacityTPerHa * p.grazingAreaHa, p.grassHalfSaturationTPerHa * p.grazingAreaHa));
        }
        if (m.equations().contains("M_i(t)")) {
            lines.add(p.events.isEmpty()
                ? "M_i(t) = 0: a scenario run has no culls or relocations (the History replay adds them)."
                : String.format(Locale.ROOT, "M_i(t): %d known management events are applied.", p.events.size()));
        }
        if (lines.isEmpty()) {
            lines.add("All terms are active; this model has no switchable terms.");
        }
        return "<html><span style='color:#1F5C3A'>● in use</span> &nbsp;" + String.join("<br>", lines) + "</html>";
    }

    private static String grassNotes(PopulationModel m, ModelParameters p) {
        String use = m.parameterGroups().contains(ParameterGroup.GRAZING)
            ? "GP(T(t)) drives grass growth and die-back in every season."
            : "Only grassFactor enters, scaling K_i with warming; 60 kg/ha/month and 5600 ha cancel in the ratio.";
        return "<html>" + use + "</html>";
    }
}
