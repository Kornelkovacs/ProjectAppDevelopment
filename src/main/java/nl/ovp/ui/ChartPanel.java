package nl.ovp.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.GeneralPath;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JPanel;

import nl.ovp.model.SeasonalGrazingModel;

/**
 * A dependency-free chart drawn with Java2D. It draws one {@link ChartData} in one
 * of four views ({@link ChartType}):
 * <ul>
 *   <li><b>line</b>: every series against x, with shaded bands (die-off, culls) and
 *       hollow markers for doubtful observations;</li>
 *   <li><b>stacked area</b>: the herbivore series added up, against the 1,100 policy
 *       total. A value missing <em>before</em> a series' first value counts as 0 (the
 *       species was not yet introduced); a value missing later is a gap;</li>
 *   <li><b>bar</b>: grouped bars per x (whole years only for a monthly time series);</li>
 *   <li><b>scatter / phase plot</b>: one series against another, joined in time order.</li>
 * </ul>
 * One y axis only: series in another unit are not drawn but listed in the notes.
 * Moving the mouse over the plot shows the values at that point.
 */
public final class ChartPanel extends JPanel {

    private static final int MARGIN_LEFT = 72;
    private static final int MARGIN_RIGHT = 200;
    private static final int MARGIN_TOP = 46;
    private static final int MARGIN_BOTTOM = 54;
    private static final int MAX_BAR_GROUPS = 40;

    private ChartData data;
    private ChartType type = ChartType.LINE;
    private int phaseX = 0;
    private int phaseY = 1;
    private String emptyMessage = "No simulation run yet. Press Run simulation.";
    private Point mouse;

    public ChartPanel() {
        setBackground(Theme.CHART_SURFACE);
        setPreferredSize(new Dimension(820, 520));
        MouseAdapter hover = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                mouse = e.getPoint();
                repaint();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                mouse = null;
                repaint();
            }
        };
        addMouseMotionListener(hover);
        addMouseListener(hover);
    }

    /** Shows {@code data} (null: the empty message) and fires a "data" property change. */
    void setData(ChartData data) {
        ChartData old = this.data;
        this.data = data;
        clampPhaseAxes();
        repaint();
        firePropertyChange("data", old, data);
    }

    ChartData getData() {
        return data;
    }

    void setChartType(ChartType type) {
        this.type = type;
        repaint();
    }

    ChartType getChartType() {
        return type;
    }

    /** Series indices (into {@link ChartData#series}) for the x and y axis of the phase plot. */
    void setPhaseAxes(int xSeries, int ySeries) {
        this.phaseX = xSeries;
        this.phaseY = ySeries;
        clampPhaseAxes();
        repaint();
    }

    void setEmptyMessage(String message) {
        this.emptyMessage = message;
        repaint();
    }

    private void clampPhaseAxes() {
        int n = data == null ? 0 : data.series.size();
        if (n < 2) {
            return;
        }
        phaseX = Math.max(0, Math.min(n - 1, phaseX));
        phaseY = Math.max(0, Math.min(n - 1, phaseY));
    }

    /** True for series measured in animals; false for e.g. grass in tonnes. */
    static boolean isPlotted(String seriesName) {
        return !SeasonalGrazingModel.GRASS_SERIES.equals(seriesName);
    }

    /** The chart as an image, without the hover readout (for PNG export). */
    BufferedImage toImage() {
        int w = Math.max(getWidth(), 400);
        int h = Math.max(getHeight(), 300);
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Point saved = mouse;
        mouse = null;
        Graphics2D g = image.createGraphics();
        try {
            draw(g, w, h);
        } finally {
            g.dispose();
            mouse = saved;
        }
        return image;
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            draw(g2, getWidth(), getHeight());
        } finally {
            g2.dispose();
        }
    }

    // ------------------------------------------------------------------ drawing

    /** Plot rectangle plus the linear mapping from data to pixels. */
    private static final class Frame {
        final int left;
        final int top;
        final int width;
        final int height;
        double xMin;
        double xMax;
        double xStep;
        double yMin;
        double yMax;
        double yStep;

        Frame(int left, int top, int width, int height) {
            this.left = left;
            this.top = top;
            this.width = width;
            this.height = height;
        }

        int right() {
            return left + width;
        }

        int bottom() {
            return top + height;
        }

        double px(double x) {
            return left + (x - xMin) / (xMax - xMin) * width;
        }

        double py(double y) {
            return bottom() - (y - yMin) / (yMax - yMin) * height;
        }

        double xAt(double px) {
            return xMin + (px - left) / width * (xMax - xMin);
        }

        boolean contains(Point p) {
            return p != null && p.x >= left && p.x <= right() && p.y >= top && p.y <= bottom();
        }
    }

    private void draw(Graphics2D g2, int width, int height) {
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setColor(Theme.CHART_SURFACE);
        g2.fillRect(0, 0, width, height);

        g2.setFont(Theme.TITLE_FONT);
        g2.setColor(Theme.PURPLE);
        g2.drawString(data == null ? "" : data.title, MARGIN_LEFT, 26);

        if (data == null || data.isEmpty()) {
            g2.setFont(Theme.LABEL_FONT);
            g2.setColor(Theme.TEXT_MUTED);
            g2.drawString(emptyMessage, MARGIN_LEFT, height / 2);
            return;
        }
        Frame f = new Frame(MARGIN_LEFT, MARGIN_TOP,
            Math.max(10, width - MARGIN_LEFT - MARGIN_RIGHT), Math.max(10, height - MARGIN_TOP - MARGIN_BOTTOM));
        Color[] colors = seriesColors();

        ChartType view = type;
        if (view == ChartType.SCATTER && data.series.size() < 2) {
            view = ChartType.LINE;
        }
        if (view == ChartType.STACKED_AREA && !data.hasStackableSeries()) {
            view = ChartType.LINE;
        }
        switch (view) {
            case STACKED_AREA:
                drawStacked(g2, f, colors);
                break;
            case BAR:
                drawBars(g2, f, colors);
                break;
            case SCATTER:
                drawScatter(g2, f);
                break;
            default:
                drawLines(g2, f, colors);
                break;
        }
        drawLegend(g2, f.right() + 18, f.top, colors, view, height);
    }

    /** Colour per series: by animal, so model and observed cattle share a colour; others in fixed order. */
    private Color[] seriesColors() {
        Color[] colors = new Color[data.series.size()];
        List<String> others = new ArrayList<>();
        for (int s = 0; s < colors.length; s++) {
            String entity = data.series.get(s).entity();
            if (!isAnimal(entity) && !others.contains(entity)) {
                others.add(entity);
            }
            colors[s] = Theme.seriesColor(entity, others.indexOf(entity));
        }
        return colors;
    }

    private static boolean isAnimal(String entity) {
        return ChartData.isHerbivore(entity) || "Wolves".equals(entity);
    }

    // --- line view

    private void drawLines(Graphics2D g2, Frame f, Color[] colors) {
        setXRange(f, data.x[0], data.x[data.x.length - 1], 8);
        double yMax = 0;
        double yMin = 0;
        for (ChartData.Series s : data.series) {
            yMax = Math.max(yMax, max(s.values()));
            yMin = Math.min(yMin, min(s.values()));
        }
        setYRange(f, yMin, yMax);
        drawBands(g2, f);
        drawAxes(g2, f, data.xLabel, data.yLabel);

        for (int s = 0; s < data.series.size(); s++) {
            ChartData.Series series = data.series.get(s);
            g2.setColor(colors[s]);
            if (series.mark() != ChartData.Mark.POINTS) {
                g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(path(f, data.x, series.values()));
            }
            if (series.mark() != ChartData.Mark.LINE) {
                for (int i = 0; i < data.x.length; i++) {
                    double v = series.values()[i];
                    if (!Double.isNaN(v)) {
                        drawDot(g2, f.px(data.x[i]), f.py(v), colors[s], series.isDoubtful(i), 4);
                    }
                }
            }
        }

        if (f.contains(mouse)) {
            int i = nearestIndex(data.x, f.xAt(mouse.x));
            drawCrosshair(g2, f, f.px(data.x[i]));
            List<String> lines = new ArrayList<>();
            List<Color> swatches = new ArrayList<>();
            lines.add(formatX(data.x[i]));
            swatches.add(null);
            for (int s = 0; s < data.series.size(); s++) {
                double v = data.series.get(s).values()[i];
                if (Double.isNaN(v)) {
                    continue;
                }
                drawDot(g2, f.px(data.x[i]), f.py(v), colors[s], data.series.get(s).isDoubtful(i), 4);
                lines.add(data.series.get(s).name() + ": " + formatValue(v)
                    + (data.series.get(s).isDoubtful(i) ? " (doubtful)" : ""));
                swatches.add(colors[s]);
            }
            drawTooltip(g2, f, lines, swatches);
        }
    }

    /** A polyline through the non-NaN points, broken at every NaN. */
    private static GeneralPath path(Frame f, double[] x, double[] y) {
        GeneralPath p = new GeneralPath();
        boolean penDown = false;
        for (int i = 0; i < x.length; i++) {
            if (Double.isNaN(y[i])) {
                penDown = false;
                continue;
            }
            if (penDown) {
                p.lineTo(f.px(x[i]), f.py(y[i]));
            } else {
                p.moveTo(f.px(x[i]), f.py(y[i]));
                penDown = true;
            }
        }
        return p;
    }

    // --- stacked view

    private void drawStacked(Graphics2D g2, Frame f, Color[] colors) {
        List<Integer> layers = new ArrayList<>();
        for (int s = 0; s < data.series.size(); s++) {
            if (data.series.get(s).stackable()) {
                layers.add(s);
            }
        }
        int n = data.x.length;
        double[][] upper = new double[layers.size()][n];
        boolean[] valid = new boolean[n];
        double yMax = 0;
        for (int i = 0; i < n; i++) {
            double sum = 0;
            valid[i] = true;
            for (int l = 0; l < layers.size(); l++) {
                double[] v = data.series.get(layers.get(l)).values();
                double value = v[i];
                if (Double.isNaN(value)) {
                    if (firstValueIndex(v) > i) {
                        value = 0; // species not yet introduced
                    } else {
                        valid[i] = false;
                        value = 0;
                    }
                }
                sum += value;
                upper[l][i] = sum;
            }
            if (valid[i]) {
                yMax = Math.max(yMax, sum);
            }
        }
        boolean hasReference = !Double.isNaN(data.stackReference);
        setXRange(f, data.x[0], data.x[n - 1], 8);
        setYRange(f, 0, Math.max(yMax, hasReference ? data.stackReference * 1.05 : 0));
        drawBands(g2, f);
        drawAxes(g2, f, data.xLabel, "total " + data.yLabel);

        for (int l = 0; l < layers.size(); l++) {
            Color c = colors[layers.get(l)];
            int i = 0;
            while (i < n) {
                if (!valid[i]) {
                    i++;
                    continue;
                }
                int start = i;
                while (i < n && valid[i]) {
                    i++;
                }
                GeneralPath area = new GeneralPath();
                area.moveTo(f.px(data.x[start]), f.py(upper[l][start]));
                for (int k = start + 1; k < i; k++) {
                    area.lineTo(f.px(data.x[k]), f.py(upper[l][k]));
                }
                for (int k = i - 1; k >= start; k--) {
                    area.lineTo(f.px(data.x[k]), f.py(l == 0 ? 0 : upper[l - 1][k]));
                }
                area.closePath();
                g2.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 215));
                g2.fill(area);
                // Surface-coloured edge between layers, so neighbouring fills stay apart.
                g2.setColor(Theme.CHART_SURFACE);
                g2.setStroke(new BasicStroke(1.5f));
                GeneralPath edge = new GeneralPath();
                edge.moveTo(f.px(data.x[start]), f.py(upper[l][start]));
                for (int k = start + 1; k < i; k++) {
                    edge.lineTo(f.px(data.x[k]), f.py(upper[l][k]));
                }
                g2.draw(edge);
            }
        }

        if (hasReference) {
            double y = f.py(data.stackReference);
            g2.setColor(Theme.PURPLE);
            g2.setStroke(new BasicStroke(1.5f));
            g2.draw(new Line2D.Double(f.left, y, f.right(), y));
            g2.setFont(Theme.SMALL_FONT);
            String label = data.stackReferenceLabel;
            int w = g2.getFontMetrics().stringWidth(label);
            g2.setColor(Theme.CHART_SURFACE);
            g2.fillRect(f.right() - w - 8, (int) y - 15, w + 6, 13);
            g2.setColor(Theme.PURPLE);
            g2.drawString(label, f.right() - w - 5, (int) y - 4);
        }

        if (f.contains(mouse)) {
            int i = nearestIndex(data.x, f.xAt(mouse.x));
            drawCrosshair(g2, f, f.px(data.x[i]));
            List<String> lines = new ArrayList<>();
            List<Color> swatches = new ArrayList<>();
            lines.add(formatX(data.x[i]));
            swatches.add(null);
            if (valid[i]) {
                for (int l = layers.size() - 1; l >= 0; l--) {
                    ChartData.Series s = data.series.get(layers.get(l));
                    double v = s.values()[i];
                    lines.add(s.entity() + ": " + (Double.isNaN(v) ? "0 (not yet present)" : formatValue(v)));
                    swatches.add(colors[layers.get(l)]);
                }
                lines.add("Total: " + formatValue(upper[layers.size() - 1][i]));
            } else {
                lines.add("no complete count this year");
            }
            swatches.add(null);
            drawTooltip(g2, f, lines, swatches);
        }
    }

    private static int firstValueIndex(double[] v) {
        for (int i = 0; i < v.length; i++) {
            if (!Double.isNaN(v[i])) {
                return i;
            }
        }
        return v.length;
    }

    // --- bar view

    /** The x indices that get a bar group: all of them, or whole years only, at most {@link #MAX_BAR_GROUPS}. */
    private int[] barGroups() {
        List<Integer> idx = new ArrayList<>();
        if (data.x.length <= MAX_BAR_GROUPS) {
            for (int i = 0; i < data.x.length; i++) {
                idx.add(i);
            }
        } else {
            for (int i = 0; i < data.x.length; i++) {
                if (Math.abs(data.x[i] - Math.rint(data.x[i])) < 1e-6) {
                    idx.add(i);
                }
            }
            if (idx.isEmpty()) {
                idx.add(0);
            }
            int keepEvery = (int) Math.ceil(idx.size() / (double) MAX_BAR_GROUPS);
            List<Integer> thinned = new ArrayList<>();
            for (int k = 0; k < idx.size(); k += keepEvery) {
                thinned.add(idx.get(k));
            }
            idx = thinned;
        }
        return idx.stream().mapToInt(Integer::intValue).toArray();
    }

    private void drawBars(Graphics2D g2, Frame f, Color[] colors) {
        int[] groups = barGroups();
        double first = data.x[groups[0]];
        double last = data.x[groups[groups.length - 1]];
        double spacing = groups.length > 1 ? (last - first) / (groups.length - 1) : 1.0;
        setXRange(f, first - spacing / 2, last + spacing / 2, 8);
        f.xMin = first - spacing / 2; // bars fill the plot edge to edge
        f.xMax = last + spacing / 2;
        double yMax = 0;
        double yMin = 0;
        for (ChartData.Series s : data.series) {
            for (int i : groups) {
                if (!Double.isNaN(s.values()[i])) {
                    yMax = Math.max(yMax, s.values()[i]);
                    yMin = Math.min(yMin, s.values()[i]);
                }
            }
        }
        setYRange(f, yMin, yMax);
        drawBands(g2, f);
        drawAxes(g2, f, data.xLabel, data.yLabel);

        int ns = data.series.size();
        double groupPx = f.width / (double) groups.length * 0.82;
        double gap = groupPx / ns > 5 ? 2 : 0;
        double barPx = Math.max(1, (groupPx - gap * (ns - 1)) / ns);
        int hovered = f.contains(mouse) ? nearestGroup(groups, f.xAt(mouse.x)) : -1;
        for (int gi = 0; gi < groups.length; gi++) {
            int i = groups[gi];
            double left = f.px(data.x[i]) - groupPx / 2;
            if (gi == hovered) {
                g2.setColor(Theme.BLUE_TINT);
                g2.fill(new Rectangle2D.Double(left - 3, f.top, groupPx + 6, f.height));
            }
            for (int s = 0; s < ns; s++) {
                ChartData.Series series = data.series.get(s);
                double v = series.values()[i];
                if (Double.isNaN(v) || v == 0) {
                    continue;
                }
                double x = left + s * (barPx + gap);
                double top = Math.min(f.py(v), f.py(0));
                Rectangle2D bar = new Rectangle2D.Double(x, top, barPx, Math.abs(f.py(v) - f.py(0)));
                Color c = colors[s];
                if (series.isDoubtful(i)) {
                    g2.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 80));
                    g2.fill(bar);
                    g2.setColor(c);
                    g2.setStroke(new BasicStroke(1f));
                    g2.draw(bar);
                } else {
                    g2.setColor(c);
                    g2.fill(bar);
                }
            }
        }
        if (hovered >= 0) {
            int i = groups[hovered];
            List<String> lines = new ArrayList<>();
            List<Color> swatches = new ArrayList<>();
            lines.add(formatX(data.x[i]));
            swatches.add(null);
            for (int s = 0; s < ns; s++) {
                double v = data.series.get(s).values()[i];
                if (!Double.isNaN(v)) {
                    lines.add(data.series.get(s).name() + ": " + formatValue(v)
                        + (data.series.get(s).isDoubtful(i) ? " (doubtful)" : ""));
                    swatches.add(colors[s]);
                }
            }
            drawTooltip(g2, f, lines, swatches);
        }
    }

    private int nearestGroup(int[] groups, double x) {
        int best = 0;
        for (int gi = 1; gi < groups.length; gi++) {
            if (Math.abs(data.x[groups[gi]] - x) < Math.abs(data.x[groups[best]] - x)) {
                best = gi;
            }
        }
        return best;
    }

    // --- scatter / phase view

    private void drawScatter(Graphics2D g2, Frame f) {
        ChartData.Series sx = data.series.get(phaseX);
        ChartData.Series sy = data.series.get(phaseY);
        double[] xv = sx.values();
        double[] yv = sy.values();
        setXRange(f, 0, Math.max(max(xv), 1e-9), 8);
        f.xMin = 0;
        setYRange(f, 0, max(yv));
        drawAxes(g2, f, sx.name(), sy.name());

        int n = 0;
        for (int i = 0; i < xv.length; i++) {
            if (!Double.isNaN(xv[i]) && !Double.isNaN(yv[i])) {
                n++;
            }
        }
        // Trajectory in time order, then the points on top.
        g2.setColor(new Color(0xB8B8C4));
        g2.setStroke(new BasicStroke(1f));
        GeneralPath trajectory = new GeneralPath();
        boolean penDown = false;
        for (int i = 0; i < xv.length; i++) {
            if (Double.isNaN(xv[i]) || Double.isNaN(yv[i])) {
                penDown = false;
                continue;
            }
            if (penDown) {
                trajectory.lineTo(f.px(xv[i]), f.py(yv[i]));
            } else {
                trajectory.moveTo(f.px(xv[i]), f.py(yv[i]));
                penDown = true;
            }
        }
        g2.draw(trajectory);
        double r = n > 80 ? 2.5 : 4;
        int firstIdx = -1;
        int lastIdx = -1;
        for (int i = 0; i < xv.length; i++) {
            if (Double.isNaN(xv[i]) || Double.isNaN(yv[i])) {
                continue;
            }
            if (firstIdx < 0) {
                firstIdx = i;
            }
            lastIdx = i;
            drawDot(g2, f.px(xv[i]), f.py(yv[i]), Theme.BLUE, sx.isDoubtful(i) || sy.isDoubtful(i), r);
        }
        if (firstIdx >= 0) {
            labelPoint(g2, f, xv[firstIdx], yv[firstIdx], "start " + formatX(data.x[firstIdx]), Theme.GREEN);
            labelPoint(g2, f, xv[lastIdx], yv[lastIdx], "end " + formatX(data.x[lastIdx]), Theme.PURPLE);
        }

        if (f.contains(mouse)) {
            int best = -1;
            double bestDistance = 14 * 14;
            for (int i = 0; i < xv.length; i++) {
                if (Double.isNaN(xv[i]) || Double.isNaN(yv[i])) {
                    continue;
                }
                double dx = f.px(xv[i]) - mouse.x;
                double dy = f.py(yv[i]) - mouse.y;
                if (dx * dx + dy * dy < bestDistance) {
                    bestDistance = dx * dx + dy * dy;
                    best = i;
                }
            }
            if (best >= 0) {
                drawDot(g2, f.px(xv[best]), f.py(yv[best]), Theme.PURPLE, false, 5);
                List<String> lines = List.of(formatX(data.x[best]),
                    sx.name() + ": " + formatValue(xv[best]), sy.name() + ": " + formatValue(yv[best]));
                List<Color> swatches = new ArrayList<>();
                swatches.add(null);
                swatches.add(null);
                swatches.add(null);
                drawTooltip(g2, f, lines, swatches);
            }
        }
    }

    private static void labelPoint(Graphics2D g2, Frame f, double x, double y, String text, Color color) {
        double px = f.px(x);
        double py = f.py(y);
        g2.setColor(color);
        g2.setStroke(new BasicStroke(2f));
        g2.draw(new Ellipse2D.Double(px - 7, py - 7, 14, 14));
        g2.setFont(Theme.SMALL_FONT);
        int w = g2.getFontMetrics().stringWidth(text);
        double tx = px + 10 + w > f.right() ? px - 10 - w : px + 10;
        g2.drawString(text, (float) tx, (float) py - 8);
    }

    // ------------------------------------------------------------------ shared parts

    private void setXRange(Frame f, double min, double max, int ticks) {
        if (!(max > min)) {
            max = min + 1;
        }
        f.xStep = niceNumber((max - min) / ticks, true);
        f.xMin = min;
        f.xMax = max;
    }

    private static void setYRange(Frame f, double min, double max) {
        if (!(max > min)) {
            max = min + 1;
        }
        f.yStep = niceNumber((max - min) / 6.0, true);
        f.yMin = Math.floor(min / f.yStep) * f.yStep;
        f.yMax = Math.ceil(max / f.yStep) * f.yStep;
    }

    private void drawAxes(Graphics2D g2, Frame f, String xLabel, String yLabel) {
        g2.setFont(Theme.LABEL_FONT);
        FontMetrics fm = g2.getFontMetrics();
        DecimalFormat yFormat = new DecimalFormat(f.yStep < 1 ? "0.0#" : "#,##0");
        g2.setStroke(new BasicStroke(1f));
        for (double y = f.yMin; y <= f.yMax + 1e-9; y += f.yStep) {
            double py = f.py(y);
            g2.setColor(Theme.CHART_GRID);
            g2.draw(new Line2D.Double(f.left, py, f.right(), py));
            g2.setColor(Theme.CHART_AXIS);
            String label = yFormat.format(Math.abs(y) < f.yStep * 1e-6 ? 0.0 : y);
            g2.drawString(label, f.left - fm.stringWidth(label) - 8, (float) py + 4);
        }
        boolean yearAxis = data.xIsYear && type != ChartType.SCATTER;
        DecimalFormat xFormat = new DecimalFormat(yearAxis ? "0" : (f.xStep < 1 ? "0.0#" : "#,##0"));
        double firstTick = Math.ceil(f.xMin / f.xStep - 1e-9) * f.xStep;
        for (double x = firstTick; x <= f.xMax + 1e-9; x += f.xStep) {
            double px = f.px(x);
            g2.setColor(Theme.CHART_GRID);
            g2.draw(new Line2D.Double(px, f.top, px, f.bottom()));
            g2.setColor(Theme.CHART_AXIS);
            String label = xFormat.format(Math.abs(x) < f.xStep * 1e-6 ? 0.0 : x); // never "-0"
            g2.drawString(label, (float) px - fm.stringWidth(label) / 2f, f.bottom() + 18);
        }
        g2.setColor(Theme.CHART_AXIS);
        g2.draw(new Line2D.Double(f.left, f.bottom(), f.right(), f.bottom()));
        g2.draw(new Line2D.Double(f.left, f.top, f.left, f.bottom()));
        g2.drawString(xLabel, f.right() - fm.stringWidth(xLabel), f.bottom() + 38);
        g2.drawString(yLabel, f.left - 60, f.top - 10);
    }

    private void drawBands(Graphics2D g2, Frame f) {
        g2.setFont(Theme.SMALL_FONT);
        java.awt.Shape oldClip = g2.getClip();
        g2.clipRect(f.left, f.top, f.width + 1, f.height); // labels never run into the legend
        int labelRow = 0;
        for (ChartData.Band band : data.bands) {
            double from = Math.max(band.from(), f.xMin);
            double to = Math.min(band.to(), f.xMax);
            if (to <= from) {
                continue;
            }
            double x0 = f.px(from);
            double x1 = Math.max(f.px(to), x0 + 2);
            g2.setColor(Theme.CHART_BAND);
            g2.fill(new Rectangle2D.Double(x0, f.top, x1 - x0, f.height));
            g2.setColor(Theme.PURPLE);
            g2.drawString(band.label(), (float) x0 + 2, f.top + 12 + 12 * (labelRow++ % 4));
        }
        g2.setClip(oldClip);
    }

    private static void drawCrosshair(Graphics2D g2, Frame f, double px) {
        g2.setColor(new Color(0x9A9AA6));
        g2.setStroke(new BasicStroke(1f));
        g2.draw(new Line2D.Double(px, f.top, px, f.bottom()));
    }

    /** A dot with a 2px surface-coloured ring; hollow if doubtful. */
    private static void drawDot(Graphics2D g2, double px, double py, Color color, boolean hollow, double r) {
        Ellipse2D dot = new Ellipse2D.Double(px - r, py - r, 2 * r, 2 * r);
        g2.setColor(Theme.CHART_SURFACE);
        g2.fill(new Ellipse2D.Double(px - r - 2, py - r - 2, 2 * r + 4, 2 * r + 4));
        if (hollow) {
            g2.setColor(Theme.CHART_SURFACE);
            g2.fill(dot);
            g2.setColor(color);
            g2.setStroke(new BasicStroke(1.8f));
            g2.draw(dot);
        } else {
            g2.setColor(color);
            g2.fill(dot);
        }
    }

    private void drawTooltip(Graphics2D g2, Frame f, List<String> lines, List<Color> swatches) {
        g2.setFont(Theme.LABEL_FONT);
        FontMetrics fm = g2.getFontMetrics();
        int lineHeight = fm.getHeight() + 1;
        int w = 0;
        for (String line : lines) {
            w = Math.max(w, fm.stringWidth(line));
        }
        w += 30;
        int h = lines.size() * lineHeight + 10;
        int x = mouse.x + 16;
        int y = mouse.y + 12;
        if (x + w > f.right()) {
            x = mouse.x - w - 16;
        }
        if (y + h > f.bottom()) {
            y = Math.max(f.top, f.bottom() - h);
        }
        RoundRectangle2D box = new RoundRectangle2D.Double(x, y, w, h, 8, 8);
        g2.setColor(new Color(255, 255, 255, 240));
        g2.fill(box);
        g2.setColor(new Color(0xC9C9D3));
        g2.setStroke(new BasicStroke(1f));
        g2.draw(box);
        for (int i = 0; i < lines.size(); i++) {
            int ty = y + 5 + (i + 1) * lineHeight - 4;
            Color swatch = i < swatches.size() ? swatches.get(i) : null;
            if (swatch != null) {
                g2.setColor(swatch);
                g2.fill(new RoundRectangle2D.Double(x + 9, ty - 9, 10, 10, 3, 3));
            }
            g2.setColor(i == 0 ? Theme.PURPLE : Theme.TEXT);
            g2.drawString(lines.get(i), x + (swatch != null || i > 0 ? 24 : 9), ty);
        }
    }

    private void drawLegend(Graphics2D g2, int x, int y, Color[] colors, ChartType view, int height) {
        g2.setFont(Theme.LABEL_FONT);
        int lineHeight = 20;
        int row = 0;
        boolean anyDoubtful = false;
        if (view == ChartType.SCATTER) {
            g2.setColor(Theme.TEXT);
            g2.drawString("x: " + data.series.get(phaseX).name(), x, y + 11);
            g2.drawString("y: " + data.series.get(phaseY).name(), x, y + 11 + lineHeight);
            row = 2;
            anyDoubtful = data.series.get(phaseX).doubtful() != null || data.series.get(phaseY).doubtful() != null;
        } else {
            for (int s = 0; s < data.series.size(); s++) {
                ChartData.Series series = data.series.get(s);
                boolean shown = view != ChartType.STACKED_AREA || series.stackable();
                int ly = y + row * lineHeight;
                Color c = shown ? colors[s] : new Color(0xC8C8C8);
                if (series.mark() == ChartData.Mark.POINTS && view == ChartType.LINE) {
                    drawDot(g2, x + 7, ly + 6, c, false, 4);
                } else {
                    g2.setColor(c);
                    g2.fill(new RoundRectangle2D.Double(x, ly, 14, 12, 4, 4));
                }
                g2.setColor(shown ? Theme.TEXT : Theme.TEXT_MUTED);
                String label = series.name() + (series.legendValue().isEmpty() ? "" : "  " + series.legendValue())
                    + (shown ? "" : "  (not stacked)");
                g2.drawString(label, x + 20, ly + 11);
                row++;
                anyDoubtful |= series.doubtful() != null;
            }
        }
        List<String> notes = new ArrayList<>(data.notes);
        if (anyDoubtful) {
            notes.add("Hollow / pale = doubtful count (reliable = False in the data).");
        }
        g2.setFont(Theme.SMALL_FONT);
        g2.setColor(Theme.TEXT_MUTED);
        int ny = y + row * lineHeight + 14;
        int maxWidth = MARGIN_RIGHT - 28;
        for (String note : notes) {
            for (String line : wrap(note, g2.getFontMetrics(), maxWidth)) {
                if (ny > height - 10) {
                    return;
                }
                g2.drawString(line, x, ny);
                ny += 14;
            }
            ny += 6;
        }
    }

    private static List<String> wrap(String text, FontMetrics fm, int maxWidth) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String candidate = line.length() == 0 ? word : line + " " + word;
            if (fm.stringWidth(candidate) > maxWidth && line.length() > 0) {
                lines.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(candidate);
            }
        }
        if (line.length() > 0) {
            lines.add(line.toString());
        }
        return lines;
    }

    private String formatX(double x) {
        if (data.xIsYear) {
            double frac = x - Math.floor(x);
            if (Math.abs(frac) < 1e-6 || Math.abs(frac - 1) < 1e-6) {
                return String.format("%s %.0f", data.xLabel, Math.rint(x));
            }
            return String.format("%s %.2f", data.xLabel, x);
        }
        return data.xLabel + " " + formatValue(x);
    }

    private static String formatValue(double v) {
        return Math.abs(v) >= 100 || v == Math.rint(v) ? String.format("%,.0f", v) : String.format("%.2f", v);
    }

    private static double max(double[] values) {
        double max = 0;
        for (double v : values) {
            if (!Double.isNaN(v)) {
                max = Math.max(max, v);
            }
        }
        return max;
    }

    private static double min(double[] values) {
        double min = 0;
        for (double v : values) {
            if (!Double.isNaN(v)) {
                min = Math.min(min, v);
            }
        }
        return min;
    }

    private static int nearestIndex(double[] x, double value) {
        int best = 0;
        for (int i = 1; i < x.length; i++) {
            if (Math.abs(x[i] - value) < Math.abs(x[best] - value)) {
                best = i;
            }
        }
        return best;
    }

    /**
     * Rounds {@code range} to a "nice" step size (1, 2 or 5 times a power of
     * ten) for readable axis ticks. Classic algorithm, see Heckbert, "Nice
     * Numbers for Graph Labels", Graphics Gems I (1990).
     */
    static double niceNumber(double range, boolean round) {
        if (range <= 0) {
            return 1.0;
        }
        double exponent = Math.floor(Math.log10(range));
        double fraction = range / Math.pow(10, exponent);
        double niceFraction;
        if (round) {
            if (fraction < 1.5) {
                niceFraction = 1;
            } else if (fraction < 3) {
                niceFraction = 2;
            } else if (fraction < 7) {
                niceFraction = 5;
            } else {
                niceFraction = 10;
            }
        } else {
            if (fraction <= 1) {
                niceFraction = 1;
            } else if (fraction <= 2) {
                niceFraction = 2;
            } else if (fraction <= 5) {
                niceFraction = 5;
            } else {
                niceFraction = 10;
            }
        }
        return niceFraction * Math.pow(10, exponent);
    }
}
