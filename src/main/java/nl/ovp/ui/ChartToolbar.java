package nl.ovp.ui;

import java.awt.Component;
import java.awt.FlowLayout;

import javax.swing.DefaultListCellRenderer;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;

/**
 * The row above a chart: the chart type, and for the scatter / phase plot the
 * series on each axis. Extra controls of a tab (buttons, check boxes) are added
 * to the same row with {@link #add(Component)}.
 */
final class ChartToolbar extends JPanel {

    private final ChartPanel chart;
    private final JComboBox<ChartType> typeCombo;
    private final JComboBox<String> xCombo = new JComboBox<>();
    private final JComboBox<String> yCombo = new JComboBox<>();
    private final JLabel xLabel = new JLabel("x:");
    private final JLabel yLabel = new JLabel("y:");
    private boolean updating;

    ChartToolbar(ChartPanel chart, ChartType... allowed) {
        super(new FlowLayout(FlowLayout.LEFT, 8, 4));
        this.chart = chart;
        setBackground(Theme.GREEN_BACKGROUND);
        typeCombo = new JComboBox<>(allowed);
        typeCombo.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                            boolean isSelected, boolean cellHasFocus) {
                Component c = super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof ChartType) {
                    list.setToolTipText(((ChartType) value).description());
                }
                return c;
            }
        });
        typeCombo.setToolTipText("How to draw the data");
        typeCombo.addActionListener(e -> {
            ChartType type = (ChartType) typeCombo.getSelectedItem();
            chart.setChartType(type);
            typeCombo.setToolTipText(type.description());
            updateAxisVisibility();
        });
        xCombo.addActionListener(e -> axesChanged());
        yCombo.addActionListener(e -> axesChanged());
        add(new JLabel("Chart:"));
        add(typeCombo);
        add(xLabel);
        add(xCombo);
        add(yLabel);
        add(yCombo);
        chart.setChartType(allowed[0]);
        updateAxisVisibility();
    }

    void setChartType(ChartType type) {
        typeCombo.setSelectedItem(type);
    }

    /**
     * Call after the chart gets new data: fills the axis choices with its series and
     * keeps the axes the user chose if both series still exist; otherwise picks deer
     * against wolves if there are wolves, else the first series against the last.
     */
    void dataChanged() {
        ChartData data = chart.getData();
        updating = true;
        String oldX = (String) xCombo.getSelectedItem();
        String oldY = (String) yCombo.getSelectedItem();
        xCombo.removeAllItems();
        yCombo.removeAllItems();
        if (data != null) {
            for (ChartData.Series s : data.series) {
                xCombo.addItem(s.name());
                yCombo.addItem(s.name());
            }
            int n = data.series.size();
            int wolves = indexOf(data, "Wolves");
            int deer = indexOf(data, "Deer");
            int defaultX = wolves >= 0 && deer >= 0 ? deer : 0;
            int defaultY = wolves >= 0 ? wolves : Math.max(0, n - 1);
            int keptX = oldX == null ? -1 : indexOf(data, oldX);
            int keptY = oldY == null ? -1 : indexOf(data, oldY);
            boolean keep = keptX >= 0 && keptY >= 0 && keptX != keptY; // keep the user's choice if it still fits
            if (n > 0) {
                xCombo.setSelectedIndex(keep ? keptX : defaultX);
                yCombo.setSelectedIndex(keep ? keptY : defaultY);
            }
        }
        updating = false;
        axesChanged();
        updateAxisVisibility();
    }

    private static int indexOf(ChartData data, String name) {
        for (int i = 0; i < data.series.size(); i++) {
            if (data.series.get(i).name().equals(name)) {
                return i;
            }
        }
        return -1;
    }

    private void axesChanged() {
        if (!updating && xCombo.getSelectedIndex() >= 0 && yCombo.getSelectedIndex() >= 0) {
            chart.setPhaseAxes(xCombo.getSelectedIndex(), yCombo.getSelectedIndex());
        }
    }

    private void updateAxisVisibility() {
        boolean scatter = typeCombo.getSelectedItem() == ChartType.SCATTER;
        xLabel.setVisible(scatter);
        xCombo.setVisible(scatter);
        yLabel.setVisible(scatter);
        yCombo.setVisible(scatter);
        revalidate();
    }
}
