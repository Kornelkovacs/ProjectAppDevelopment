package nl.ovp.data;

/**
 * Large herbivores (all species together) that died in one winter, as reported by
 * the NOS, from {@code data/clean/winter_mortality_nos.csv}. {@code startYear} is
 * the first year of the winter: 2017 for winter 2017-2018.
 */
public record WinterMortality(int startYear, Double deaths) {
}
