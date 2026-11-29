package nl.ovp.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import nl.ovp.data.HerbivoreCount;
import nl.ovp.model.SeasonalGrazingModel;
import nl.ovp.solver.SimulationResult;

class ChartDataTest {

    private static SimulationResult monthly(int months, String... names) {
        double[] t = new double[months + 1];
        double[][] y = new double[months + 1][names.length];
        for (int i = 0; i <= months; i++) {
            t[i] = i / 12.0;
            for (int s = 0; s < names.length; s++) {
                y[i][s] = 100 + i;
            }
        }
        return new SimulationResult(t, y, names);
    }

    @Test
    void simulationIsOnACalendarAxisAndLeavesGrassOut() {
        ChartData d = ChartData.fromSimulation(
            monthly(24, "Cattle", "Horses", "Deer", SeasonalGrazingModel.GRASS_SERIES), 2026, "t");

        assertEquals(2026.0, d.x[0], 1e-12);
        assertEquals(2028.0, d.x[24], 1e-12);
        assertEquals(3, d.series.size()); // grass: other unit, not drawn
        assertTrue(d.notes.get(0).startsWith(SeasonalGrazingModel.GRASS_SERIES));
        assertTrue(d.series.get(0).stackable());
    }

    @Test
    void wolvesAreDrawnButNotStacked() {
        ChartData d = ChartData.fromSimulation(monthly(12, "Cattle", "Horses", "Deer", "Wolves"), 2026, "t");
        assertEquals(4, d.series.size());
        assertFalse(d.series.get(3).stackable());
    }

    @Test
    void observedCountsLandOnTheirYearWithReliabilityKept() {
        ChartData d = ChartData.fromSimulation(monthly(36, "Cattle", "Horses", "Deer"), 2016, "t");
        d.addObservedCounts(List.of(
            new HerbivoreCount(2017, 200.0, 600.0, null, false),
            new HerbivoreCount(2030, 1.0, 1.0, 1.0))); // outside the run: dropped

        ChartData.Series cattle = d.series.get(3);
        assertEquals("Cattle (observed)", cattle.name());
        assertEquals(200.0, cattle.values()[12], 1e-12); // 1 January 2017 = month 12
        assertTrue(cattle.isDoubtful(12));
        assertEquals(5, d.series.size()); // no deer series: no deer value in range
    }

    @Test
    void csvLeavesGapsEmpty() {
        ChartData d = new ChartData("t", "year", "animals", true, new double[] {1990, 1991});
        d.add(new ChartData.Series("Deer", "Deer", new double[] {Double.NaN, 45}, null, ChartData.Mark.LINE, true, ""));
        assertEquals("year,Deer\n1990.0,\n1991.0,45.0\n", d.toCsv());
    }
}
