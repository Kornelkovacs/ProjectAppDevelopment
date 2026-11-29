package nl.ovp.model;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;

/**
 * Checks each model's {@link PopulationModel#parameterGroups()} against what its
 * equations actually read: changing every field of a declared group must change
 * the derivatives, changing a group the model does not declare must leave them
 * exactly as they were. The GUI greys out settings based on these declarations.
 */
class PopulationModelParameterGroupsTest {

    /** Changes every field that belongs to {@code group}. */
    private static void perturb(ParameterGroup group, ModelParameters p) {
        switch (group) {
            case GROWTH_RATE:
                scale(p.growthRate);
                break;
            case CARRYING_CAPACITY:
                scale(p.carryingCapacity);
                break;
            case COMPETITION:
                for (double[] row : p.competitionAlpha) {
                    for (int j = 0; j < row.length; j++) {
                        row[j] *= 1.3;
                    }
                }
                break;
            case CLIMATE:
                p.deltaT += 1.5;
                scale(p.climateSensitivity);
                p.grassVar *= 1.3;
                p.meanAnnualTemperature += 1.0;
                p.seasonalAmplitude *= 1.3;
                break;
            case WOLVES:
                p.initialWolves += 5;
                scale(p.attackRate);
                Arrays.fill(p.preyPreference, 0.5);
                p.handlingTime *= 1.3;
                scale(p.conversionEfficiency);
                p.wolfMortality *= 1.3;
                break;
            case GRAZING:
                p.grazingAreaHa *= 1.3;
                p.grassCapacityTPerHa *= 1.3;
                p.grassGrowthRate *= 1.3;
                p.grassHalfSaturationTPerHa *= 1.3;
                p.grassWinterDecay *= 1.3;
                p.initialGrassFraction *= 1.3;
                scale(p.intake);
                scale(p.maxBirthRate);
                scale(p.backgroundMortality);
                scale(p.winterStarvationMortality);
                break;
            default:
                throw new AssertionError(group);
        }
    }

    private static void scale(double[] values) {
        for (int i = 0; i < values.length; i++) {
            values[i] = values[i] == 0.0 ? 0.1 : values[i] * 1.3;
        }
    }

    /** Base case where every term is active: warming, deer climate sensitivity, wolves present. */
    private static ModelParameters base() {
        ModelParameters p = new ModelParameters();
        p.deltaT = 1.0;
        p.climateSensitivity[Species.DEER.ordinal()] = 0.02;
        p.initialWolves = 10;
        return p;
    }

    /** Derivatives at the initial state at a time in autumn, plus the initial state itself. */
    private static double[] response(PopulationModel model, Consumer<ModelParameters> change) {
        ModelParameters p = base();
        change.accept(p);
        double[] y0 = model.initialState(p);
        double[] dy = model.derivatives(0.8, y0, p);
        double[] both = Arrays.copyOf(y0, y0.length + dy.length);
        System.arraycopy(dy, 0, both, y0.length, dy.length);
        return both;
    }

    @Test
    void declaredGroupsMatchWhatEachModelReads() {
        for (PopulationModel model : ModelRegistry.all()) {
            double[] reference = response(model, p -> { });
            for (ParameterGroup group : ParameterGroup.values()) {
                double[] changed = response(model, p -> perturb(group, p));
                String what = model.name() + " / " + group;
                if (model.parameterGroups().contains(group)) {
                    assertFalse(Arrays.equals(reference, changed), what + " is declared but has no effect");
                } else {
                    assertArrayEquals(reference, changed, 0.0, what + " is not declared but changes the result");
                }
            }
        }
    }

    @Test
    void everyRegisteredModelShowsItsEquations() {
        for (PopulationModel model : ModelRegistry.all()) {
            assertFalse(model.equations().isBlank(), model.name());
            assertTrue(model.equations().contains("d"), model.name());
        }
    }
}
