package nl.ovp.data;

import nl.ovp.model.Species;

/**
 * One row of {@code data/clean/herbivores_dynamics.csv}: the count on 1 January
 * of {@code year} and the births and deaths recorded for that year, per species.
 * Empty cells are {@code null}: nothing is imputed in cleaning.
 */
public record HerbivoreDynamics(int year, Species species, Double count, Double births, Double deaths,
                                boolean reliable) {
}
