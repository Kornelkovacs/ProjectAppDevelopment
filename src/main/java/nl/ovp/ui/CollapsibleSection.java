package nl.ovp.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * A titled group of settings that opens and closes when its header is clicked
 * (▸ closed, ▾ open). Rows are label + field pairs in a two-column grid, like the
 * rest of the parameter panel. A section that is not collapsible is always open
 * and has no arrow.
 * <p>
 * {@link #setStatus(String)} shows a note in the header, e.g. that the selected model
 * does not read these settings (the fields themselves are greyed out by the caller).
 */
final class CollapsibleSection extends JPanel {

    private final String title;
    private final boolean collapsible;
    private final JLabel header = new JLabel();
    private final JLabel status = new JLabel();
    private final JPanel content = new JPanel(new GridBagLayout());
    private final JPanel headerBar;
    private JComponent headerAction;
    private int row;
    private boolean expanded;

    CollapsibleSection(String title, boolean collapsible, boolean expanded) {
        super(new BorderLayout());
        this.title = title;
        this.collapsible = collapsible;
        this.expanded = expanded || !collapsible;
        setOpaque(false);

        JPanel headerBar = new JPanel(new BorderLayout(8, 0));
        headerBar.setBackground(Theme.GREEN_TINT);
        headerBar.setBorder(BorderFactory.createEmptyBorder(5, 8, 5, 8));
        header.setFont(header.getFont().deriveFont(Font.BOLD));
        header.setForeground(Theme.PURPLE);
        status.setFont(Theme.SMALL_FONT.deriveFont(Font.ITALIC));
        status.setForeground(Theme.TEXT_MUTED);
        headerBar.add(header, BorderLayout.WEST);
        headerBar.add(status, BorderLayout.CENTER);
        if (collapsible) {
            headerBar.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            headerBar.setToolTipText("Click to open or close");
            headerBar.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    setExpanded(!CollapsibleSection.this.expanded);
                }
            });
        }

        content.setOpaque(false);
        content.setBorder(BorderFactory.createEmptyBorder(4, 8, 8, 4));
        add(headerBar, BorderLayout.NORTH);
        add(content, BorderLayout.CENTER);
        this.headerBar = headerBar;
        updateHeader();
    }

    /** Puts a small control (e.g. a reset link) at the right of the header. */
    void setHeaderAction(JComponent action) {
        if (headerAction != null) {
            headerBar.remove(headerAction);
        }
        headerAction = action;
        headerBar.add(action, BorderLayout.EAST);
    }

    /** Adds a label + field row and returns the label, so callers can grey it out with the field. */
    JLabel addRow(String label, Component field) {
        JLabel jLabel = new JLabel(label);
        GridBagConstraints lc = new GridBagConstraints();
        lc.gridx = 0;
        lc.gridy = row;
        lc.anchor = GridBagConstraints.WEST;
        lc.insets = new Insets(3, 0, 3, 8);
        content.add(jLabel, lc);

        GridBagConstraints fc = new GridBagConstraints();
        fc.gridx = 1;
        fc.gridy = row;
        fc.fill = GridBagConstraints.HORIZONTAL;
        fc.weightx = 1.0;
        fc.insets = new Insets(3, 0, 3, 0);
        content.add(field, fc);
        row++;
        return jLabel;
    }

    /** Adds a component spanning both columns (a note, a button row). */
    void addFull(Component component) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = row++;
        c.gridwidth = 2;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1.0;
        c.insets = new Insets(3, 0, 3, 0);
        content.add(component, c);
    }

    /** Adds a small grey sub-heading spanning both columns. */
    void addSubheading(String text) {
        JLabel label = new JLabel(text);
        label.setFont(label.getFont().deriveFont(Font.BOLD, 11f));
        label.setForeground(Theme.GREEN);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = row++;
        c.gridwidth = 2;
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(8, 0, 1, 0);
        content.add(label, c);
    }

    boolean isExpanded() {
        return expanded;
    }

    void setExpanded(boolean expanded) {
        this.expanded = expanded || !collapsible;
        content.setVisible(this.expanded);
        updateHeader();
        revalidate();
        repaint();
    }

    /** Shows a short note in the header, e.g. "not used by this model"; empty or null clears it. */
    void setStatus(String text) {
        status.setText(text == null ? "" : text);
    }

    private void updateHeader() {
        content.setVisible(expanded);
        header.setText(collapsible ? (expanded ? "▾  " : "▸  ") + title : title);
    }
}
