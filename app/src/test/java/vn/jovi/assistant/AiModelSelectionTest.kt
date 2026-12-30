package vn.jovi.assistant

import android.os.PowerManager
import org.junit.Assert.*
import org.junit.Test

class AiModelSelectionTest {
    private val small = QwenProfile.SMALL
    private val medium = QwenProfile.MEDIUM
    private val large = QwenProfile.LARGE
    private val all = setOf(large, medium, small)
    private val mib = 1024L * 1024L
    private val ample = AiResources(6_144 * mib, 512 * mib, lowMemory = false,
        lowRam = false, powerSave = false, thermal = PowerManager.THERMAL_STATUS_NONE)

    @Test fun automaticChoosesOnlyAvailableProfilesAndReservesSystemMemory() {
        assertEquals(ModelChoice(small, false), ample.choose(emptySet(), null))
        assertEquals(ModelChoice(medium, true), ample.choose(setOf(medium), null))
        assertEquals(large, ample.recommend(all))
        for ((profile, margin) in listOf(small to 128L, medium to 384L, large to 640L)) {
            val limit = ample.threshold + profile.coldBytes + margin * mib
            assertEquals(profile, ample.copy(available = limit).recommend(all))
            assertNull(ample.copy(available = limit - 1).recommend(setOf(profile)))
        }
        assertEquals(small, ample.copy(available = 1_500 * mib).recommend(all))
        assertEquals(medium, ample.copy(available = 3_200 * mib).recommend(all))
    }

    @Test fun pressureAndThermalStopsAlsoProtectManualModeAndWarmModels() {
        for (blocked in listOf(ample.copy(thermal = PowerManager.THERMAL_STATUS_SEVERE),
                ample.copy(lowMemory = true), ample.copy(available = ample.threshold))) {
            assertNull(blocked.recommend(all, warm = medium))
            assertFalse(blocked.choose(all, null).canGenerate)
            assertEquals(ModelChoice(large, false), blocked.choose(all, large, warm = large))
        }
    }

    @Test fun lowRamAndMissingMemoryEstimatesNeverAutomaticallyLoadBiggerModels() {
        for (limited in listOf(ample.copy(lowRam = true), ample.copy(available = 0, threshold = 0))) {
            assertEquals(small, limited.recommend(all))
            assertNull(limited.recommend(setOf(medium, large)))
        }
    }

    @Test fun powerAndHeatPreferSmallestAvailableWithoutOverridingManualChoice() {
        for (saving in listOf(ample.copy(powerSave = true),
                ample.copy(thermal = PowerManager.THERMAL_STATUS_MODERATE))) {
            assertEquals(small, saving.recommend(all, warm = large))
            assertEquals(medium, saving.recommend(setOf(large, medium)))
            assertEquals(ModelChoice(large, true), saving.choose(all, large, failed = large))
        }
    }

    @Test fun manualPreferenceSurvivesMissingFileAndInsufficientHeadroom() {
        assertEquals(ModelChoice(large, false), ample.choose(setOf(small), large))
        val limited = ample.copy(available = ample.threshold + medium.coldBytes)
        assertEquals(ModelChoice(large, false), limited.choose(all, large))
        assertEquals(ModelChoice(medium, true), limited.choose(all, medium))
        assertEquals(ModelChoice(small, true), limited.choose(all, null))
    }

    @Test fun reuseWarmModelWithoutChargingForItsWeightsTwice() {
        assertEquals(medium, ample.recommend(all, warm = medium))
        val tight = ample.copy(available = ample.threshold + 64 * mib)
        assertNull(tight.recommend(all))
        assertEquals(medium, tight.recommend(all, warm = medium))
        assertNull(tight.recommend(setOf(small), warm = medium))
        assertNull(tight.copy(available = tight.available - 1).recommend(all, warm = medium))
    }

    @Test fun recoveryTriesASmallerModelWithoutChangingTheStoredChoice() {
        assertEquals(small, ample.recommend(all, failed = small))
        assertEquals(medium, ample.recommend(setOf(medium, large), failed = medium))
        assertEquals(small, ample.recommend(all, failed = large))
        assertEquals(medium, ample.recommend(setOf(medium, large), failed = large))
        assertEquals(large, ample.recommend(setOf(large), failed = large))
        assertEquals(large, ample.recommend(all))
    }

    @Test fun modelSizeAdjustsPrefillUnderPressureAndNeverLoosensOtherLimits() {
        val pressure = ample.copy(available = ample.threshold + 640 * mib)
        assertEquals(AiBudget.NORMAL, pressure.budget(small))
        assertEquals(AiBudget.ECONOMY, pressure.budget(medium))
        assertEquals(AiBudget.ECONOMY, pressure.budget(large))
        assertEquals(AiBudget.LIMITED, pressure.copy(lowRam = true).budget(small))
        assertEquals(AiBudget.LIMITED, pressure.copy(available = ample.threshold + 90 * mib).budget(large))
        assertThrows(ThermalLimit::class.java) {
            pressure.copy(thermal = PowerManager.THERMAL_STATUS_SEVERE).budget(large)
        }
    }
}
