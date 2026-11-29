package nl.ovp.data;

/**
 * One row of observed herbivore counts on 1 January of {@code year}, as
 * published in "Number of large herbivores in the Oostvaardersplassen
 * 1983-2025". Counts are nullable: deer were only counted from 1992
 * onward, and some cells in the source are blank or flagged as unreliable
 * (see {@code data/README.md} for the full list of corrections applied by
 * {@code scripts/clean_data.py}).
 * <p>
 * {@code reliable} is the {@code reliable} column of {@code herbivores_counts.csv}:
 * {@code false} for the 2016-2024 counts the source marks as doubtful.
 */
public record HerbivoreCount(int year, Double cattle, Double horses, Double deer, boolean reliable) {

    /** A count with no doubt about it ({@code reliable = true}). */
    public HerbivoreCount(int year, Double cattle, Double horses, Double deer) {
        this(year, cattle, horses, deer, true);
    }
}
