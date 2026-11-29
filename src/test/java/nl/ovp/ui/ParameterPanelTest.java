package nl.ovp.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import nl.ovp.model.ModelParameters;
import nl.ovp.model.ParameterGroup;
import nl.ovp.model.Species;

class ParameterPanelTest {

    private static final int C = Species.CATTLE.ordinal();
    private static final int H = Species.HORSES.ordinal();
    private static final int D = Species.DEER.ordinal();

    @Test
    void slidersStartAtModelDefaults() {
        ParameterPanel panel = new ParameterPanel();
        ModelParameters built = panel.buildParameters();
        ModelParameters defaults = new ModelParameters();
        for (int i = 0; i < 3; i++) {
            assertEquals(defaults.carryingCapacity[i], built.carryingCapacity[i], 1e-9);
            for (int j = 0; j < 3; j++) {
                assertEquals(defaults.competitionAlpha[i][j], built.competitionAlpha[i][j], 1e-9);
            }
        }
    }

    @Test
    void sliderValuesReachModelParameters() {
        ParameterPanel panel = new ParameterPanel();
        panel.carryingCapacitySliders[C].setValue(1200);
        panel.competitionSliders[C][H].setValue(0.15); // effect of horses on cattle

        ModelParameters p = panel.buildParameters();
        assertEquals(1200, p.carryingCapacity[C], 1e-9);
        assertEquals(0.15, p.competitionAlpha[C][H], 1e-9);
        assertEquals(new ModelParameters().competitionAlpha[H][C], p.competitionAlpha[H][C], 1e-9); // untouched
        assertEquals(1.0, p.competitionAlpha[D][D], 1e-9); // diagonal stays fixed at 1
        assertNull(panel.competitionSliders[D][D]);
    }

    @Test
    void deerEffectOnCattleAndHorsesIsFixedByTheBrief() {
        ParameterPanel panel = new ParameterPanel();
        assertNull(panel.competitionSliders[C][D]);
        assertNull(panel.competitionSliders[H][D]);

        ModelParameters p = panel.buildParameters();
        assertEquals(0.3, p.competitionAlpha[C][D], 1e-12);
        assertEquals(0.3, p.competitionAlpha[H][D], 1e-12);
    }

    @Test
    void untouchedPanelBuildsTheModelDefaults() {
        ModelParameters p = new ParameterPanel().buildParameters();
        ModelParameters d = new ModelParameters();
        assertEquals(d.horizonYears, p.horizonYears, 1e-12);
        assertEquals(d.dtYears, p.dtYears, 1e-12);
        assertEquals(d.startYear, p.startYear, 1e-12);
        assertEquals(d.handlingTime, p.handlingTime, 1e-12);
        assertEquals(d.wolfMortality, p.wolfMortality, 1e-12);
        assertEquals(d.grassVar, p.grassVar, 1e-12);
        assertEquals(d.meanAnnualTemperature, p.meanAnnualTemperature, 1e-12);
        assertEquals(d.grassGrowthRate, p.grassGrowthRate, 1e-12);
        for (int i = 0; i < 3; i++) {
            assertEquals(d.growthRate[i], p.growthRate[i], 1e-12);
            assertEquals(d.attackRate[i], p.attackRate[i], 1e-12);
            assertEquals(d.preyPreference[i], p.preyPreference[i], 1e-12);
            assertEquals(d.conversionEfficiency[i], p.conversionEfficiency[i], 1e-12);
            assertEquals(d.climateSensitivity[i], p.climateSensitivity[i], 1e-12);
            assertEquals(d.intake[i], p.intake[i], 1e-12);
            assertEquals(d.maxBirthRate[i], p.maxBirthRate[i], 1e-12);
            assertEquals(d.backgroundMortality[i], p.backgroundMortality[i], 1e-12);
            assertEquals(d.winterStarvationMortality[i], p.winterStarvationMortality[i], 1e-12);
        }
        // Values fixed by the brief are not editable and stay at their defaults.
        assertEquals(20.0, p.grassOptimumTemperature, 1e-12);
        assertEquals(60.0, p.grassMaxGrowthKgPerHaPerMonth, 1e-12);
        assertEquals(5600.0, p.areaHa, 1e-12);
    }

    @Test
    void settingsTheSelectedModelIgnoresAreGreyedOut() {
        ParameterPanel panel = new ParameterPanel();
        panel.modelCombo.setSelectedIndex(0); // logistic: no wolves, no climate, no grazing
        assertFalse(panel.wolvesSpinner.isEnabled());
        assertFalse(panel.deltaTSpinner.isEnabled());
        assertFalse(panel.grazingAreaSpinner.isEnabled());
        assertTrue(panel.carryingCapacitySliders[C].isEnabled());

        panel.selectModelWith(ParameterGroup.GRAZING); // seasonal grazing: no K, no wolves
        assertTrue(panel.grazingAreaSpinner.isEnabled());
        assertTrue(panel.deltaTSpinner.isEnabled());
        assertFalse(panel.carryingCapacitySliders[C].isEnabled());
        assertFalse(panel.wolvesSpinner.isEnabled());
    }

    @Test
    void presetBSelectsTheModelWithWolves() {
        ParameterPanel panel = new ParameterPanel();
        panel.modelCombo.setSelectedIndex(0);
        panel.applyPresetB();

        assertTrue(panel.uses(ParameterGroup.WOLVES));
        ModelParameters p = panel.buildParameters();
        assertEquals(10.0, p.initialWolves, 1e-12);
        assertEquals(300.0 + 300.0 + 500.0, p.initialCattle + p.initialHorses + p.initialDeer, 1e-12);
    }

    @Test
    void resetAllRestoresEveryDefault() {
        ParameterPanel panel = new ParameterPanel();
        panel.wolvesSpinner.setValue(25.0);
        panel.grazingAreaSpinner.setValue(1880.0);
        panel.competitionSliders[D][C].setValue(1.7);
        panel.resetAllToDefaults();

        ModelParameters p = panel.buildParameters();
        ModelParameters d = new ModelParameters();
        assertEquals(d.initialWolves, p.initialWolves, 1e-12);
        assertEquals(d.grazingAreaHa, p.grazingAreaHa, 1e-12);
        assertEquals(d.competitionAlpha[D][C], p.competitionAlpha[D][C], 1e-12);
    }

    @Test
    void grazingAreaStartsAtDefaultAndReachesModelParameters() {
        ParameterPanel panel = new ParameterPanel();
        assertEquals(new ModelParameters().grazingAreaHa, panel.buildParameters().grazingAreaHa, 1e-9);

        panel.grazingAreaSpinner.setValue(1880.0);
        assertEquals(1880.0, panel.buildParameters().grazingAreaHa, 1e-9);
    }

    @Test
    void resetRestoresDefaults() {
        ParameterPanel panel = new ParameterPanel();
        panel.carryingCapacitySliders[D].setValue(100);
        panel.competitionSliders[H][C].setValue(1.5);
        panel.resetCompetitionToDefaults();

        ModelParameters p = panel.buildParameters();
        assertEquals(new ModelParameters().carryingCapacity[D], p.carryingCapacity[D], 1e-9);
        assertEquals(new ModelParameters().competitionAlpha[H][C], p.competitionAlpha[H][C], 1e-9);
    }
}
