package com.armsx2.ui.settings

import com.armsx2.config.AutoTuneStore
import com.armsx2.config.Settings
import com.armsx2.config.SettingsScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PerformancePresetTest {
    private val base = Settings().let {
        it.copy(output = it.output.copy(upscaleFloat = 3f, renderer = "vulkan", customDriverId = "turnip"))
    }

    private fun checkScope(scope: SettingsScope, initiallyEnabled: Boolean) {
        val before = base.copy(
            emuCore = base.emuCore.copy(autoTune = initiallyEnabled),
            hwFixes = base.hwFixes.copy(maxAnisotropy = 8),
        )
        val preset = selectPerformancePreset(performancePresets(before, mtvu = true), 3)
        val saved = AutoTuneStore.forSave(scope, before, preset, presetRequestsAutoTune = true)
        val loaded = when (scope) {
            SettingsScope.Global -> Settings.fromJson(saved.toJson())
            SettingsScope.Game -> Settings.merge(before, Settings.diff(before, saved))
        }
        assertTrue(loaded.emuCore.autoTune)
        assertEquals(before.hwFixes.copy(maxAnisotropy = 0), loaded.hwFixes)
        assertEquals(before.output.copy(upscaleFloat = 1f), loaded.output)
        assertEquals(3, selectedPerformanceProfile(loaded, performancePresets(loaded, true)))

        val edit = loaded.copy(output = loaded.output.copy(upscaleFloat = 2f))
        val manual = AutoTuneStore.forSave(scope, loaded, edit, presetRequestsAutoTune = false)
        assertEquals(scope == SettingsScope.Global, manual.emuCore.autoTune)
    }

    @Test fun globalPresetSurvivesReload() = checkScope(SettingsScope.Global, false)
    @Test fun gamePresetEnablesAutoTune() = checkScope(SettingsScope.Game, false)
    @Test fun gamePresetKeepsAutoTune() = checkScope(SettingsScope.Game, true)

    @Test fun overlappingProfilesHighlightTheLastSelectionInBothDirections() {
        var current = base
        for (index in listOf(1, 3, 1)) {
            current = selectPerformancePreset(performancePresets(current, true), index)
            val candidates = performancePresets(current, true)
            if (current.emuCore.autoTune) {
                assertEquals(current, candidates[1])
                assertEquals(current, candidates[3])
            }
            assertEquals(index, selectedPerformanceProfile(current, candidates))
        }
    }
}
