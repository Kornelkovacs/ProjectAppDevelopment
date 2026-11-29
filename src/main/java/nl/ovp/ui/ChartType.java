package nl.ovp.ui;

/**
 * The views a {@link ChartPanel} can draw. Each one answers a different question;
 * the tooltip says which.
 */
enum ChartType {
    LINE("Line chart", "Population over time: the main view"),
    STACKED_AREA("Stacked area (total)",
        "Herbivores stacked on each other, against the 1,100 policy total (question A)"),
    BAR("Bar chart", "Grouped bars per year (or per scenario in a sweep)"),
    SCATTER("Scatter / phase plot",
        "One series against another, e.g. deer against wolves (Gotelli ch. 6 phase plane)");

    private final String label;
    private final String description;

    ChartType(String label, String description) {
        this.label = label;
        this.description = description;
    }

    String description() {
        return description;
    }

    @Override
    public String toString() {
        return label;
    }
}
