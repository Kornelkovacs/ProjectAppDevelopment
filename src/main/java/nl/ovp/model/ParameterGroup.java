package nl.ovp.model;

/**
 * Groups of {@link ModelParameters} fields that a {@link PopulationModel} may or
 * may not read. The GUI uses {@link PopulationModel#parameterGroups()} to grey
 * out the settings that the selected model ignores, so a user never changes a
 * value that has no effect. {@code PopulationModelParameterGroupsTest} checks each
 * model's declaration by changing every field of a group and comparing the
 * derivatives.
 */
public enum ParameterGroup {
    /** Intrinsic growth rates r_i ({@link ModelParameters#growthRate}). */
    GROWTH_RATE,
    /** Carrying capacities K_i ({@link ModelParameters#carryingCapacity}). */
    CARRYING_CAPACITY,
    /** Competition coefficients alpha_ij ({@link ModelParameters#competitionAlpha}). */
    COMPETITION,
    /**
     * Temperature rise and everything it acts through: {@code deltaT},
     * climate sensitivities, and the temperature profile and growth-potential width.
     */
    CLIMATE,
    /** Wolves released and the wolf predation parameters. */
    WOLVES,
    /** Grass as a state variable: grazing area, grass constants, intake, births and mortalities. */
    GRAZING
}
