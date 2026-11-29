package nl.ovp.data;

import nl.ovp.model.ModelParameters;

/**
 * Sets up a replay of history: a run that starts from the counts observed on
 * 1 January of a given year ({@code data/clean/herbivores_counts.csv}; a species
 * not yet present starts at 0) and applies the known culls, relocations,
 * introductions and die-off ({@code data/clean/herbivore_events.csv}). Time
 * {@code t = 0} of the run is 1 January of that year. Used by the CLI's
 * {@code --replay} and by the GUI's history tab.
 */
public final class HistoryReplay {

    private HistoryReplay() {
    }

    /** Sets the start year, the observed initial counts of that year, and the known events. */
    public static void apply(ModelParameters p, int year, CsvDataLoader loader) {
        HerbivoreCount start = loader.loadHerbivores().stream()
            .filter(c -> c.year() == year)
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("No herbivore counts for year " + year));
        p.startYear = year;
        p.initialCattle = orZero(start.cattle());
        p.initialHorses = orZero(start.horses());
        p.initialDeer = orZero(start.deer());
        p.events = loader.loadEvents();
    }

    private static double orZero(Double value) {
        return value == null ? 0.0 : value;
    }
}
