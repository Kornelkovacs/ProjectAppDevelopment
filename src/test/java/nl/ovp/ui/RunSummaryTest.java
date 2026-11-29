package nl.ovp.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import nl.ovp.solver.SimulationResult;

class RunSummaryTest {

    private static SimulationResult run(double[][] states, String... names) {
        double[] t = new double[states.length];
        for (int i = 0; i < t.length; i++) {
            t[i] = i * 0.5; // half-year steps
        }
        return new SimulationResult(t, states, names);
    }

    @Test
    void constantRunIsSettledAndTotalsTheHerbivoresOnly() {
        SimulationResult r = run(new double[][] {{300, 300, 500, 4}, {300, 300, 500, 4}, {300, 300, 500, 4}},
            "Cattle", "Horses", "Deer", "Wolves");

        RunSummary s = RunSummary.of(r, 2026);

        assertTrue(s.settled());
        assertEquals(1100, s.totalHerbivores(), 1e-9); // wolves are not herbivores
        assertTrue(s.extinctions().isEmpty());
    }

    @Test
    void growthOverTheLastYearIsNotSettled() {
        SimulationResult r = run(new double[][] {{100, 100, 100}, {100, 100, 100}, {100, 100, 110}},
            "Cattle", "Horses", "Deer");

        RunSummary s = RunSummary.of(r, 2026);

        assertFalse(s.settled());
        assertEquals(10.0, s.changePercentPerYear()[2], 1e-9); // +10 % over one year
    }

    @Test
    void extinctionIsDatedAtTheFirstValueBelowOneAnimal() {
        SimulationResult r = run(new double[][] {{50, 10, 0}, {20, 10, 0}, {0.5, 10, 0}, {0.1, 10, 0}},
            "Cattle", "Horses", "Deer");

        RunSummary s = RunSummary.of(r, 2026);

        assertEquals(List.of("Cattle in 2027.0"), s.extinctions()); // deer started at 0: not an extinction
    }

    @Test
    void grassIsLeftOut() {
        SimulationResult r = run(new double[][] {{1, 1, 1, 4000}, {1, 1, 1, 100}, {1, 1, 1, 9000}},
            "Cattle", "Horses", "Deer", nl.ovp.model.SeasonalGrazingModel.GRASS_SERIES);

        RunSummary s = RunSummary.of(r, 2026);

        assertEquals(3, s.names().size());
        assertTrue(s.settled());
    }
}
