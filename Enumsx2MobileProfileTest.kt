package com.armsx2.enumsx2

import com.armsx2.config.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Enumsx2MobileProfileTest {
    @Test fun matchesA67l() =
        assertTrue(Enumsx2MobileProfile.matches(listOf("A67L Gen2")))

    @Test fun matchesBluViewUltra() =
        assertTrue(Enumsx2MobileProfile.matches(listOf("BLU", "View Ultra 5G")))

    @Test fun matchesSc9863Family() =
        assertTrue(Enumsx2MobileProfile.matches(listOf("ums512", "SC9863A")))

    @Test fun doesNotMatchUnrelatedPhone() =
        assertFalse(Enumsx2MobileProfile.matches(listOf("Pixel 10", "Tensor")))

    @Test fun detectsAdrenoAndTurnip() {
        assertEquals(Enumsx2MobileProfile.GpuFamily.ADRENO, Enumsx2MobileProfile.gpuFamily(listOf("Adreno 740")))
        assertEquals(Enumsx2MobileProfile.GpuFamily.ADRENO, Enumsx2MobileProfile.gpuFamily(listOf("Mesa Turnip")))
    }

    @Test fun distinguishesTurnipFromQualcommAdreno() {
        assertEquals(Enumsx2MobileProfile.AdrenoDriver.TURNIP, Enumsx2MobileProfile.adrenoDriver(listOf("Mesa Turnip Adreno 740")))
        assertEquals(Enumsx2MobileProfile.AdrenoDriver.FREEDRENO, Enumsx2MobileProfile.adrenoDriver(listOf("Mesa Freedreno")))
        assertEquals(Enumsx2MobileProfile.AdrenoDriver.QUALCOMM, Enumsx2MobileProfile.adrenoDriver(listOf("Qualcomm Adreno 740")))
        assertEquals(Enumsx2MobileProfile.AdrenoDriver.UNKNOWN, Enumsx2MobileProfile.adrenoDriver(listOf("Mali-G57")))
    }

    @Test fun turnipKeepsSafeVulkanCacheDefaults() {
        val s = Enumsx2MobileProfile.apply(
            Settings(),
            Enumsx2MobileProfile.GpuFamily.ADRENO,
            Enumsx2MobileProfile.AdrenoDriver.TURNIP,
        )
        assertEquals("vulkan", s.output.renderer)
        assertEquals(1, s.graphics.gpuProfile)
        assertEquals(1, s.graphics.texturePreloading)
        assertFalse(s.graphics.disableShaderCache)
        assertTrue(s.display.coalesceRenderPasses)
    }

    @Test fun detectsMaliAndPanvk() {
        assertEquals(Enumsx2MobileProfile.GpuFamily.MALI, Enumsx2MobileProfile.gpuFamily(listOf("Mali-G57")))
        assertEquals(Enumsx2MobileProfile.GpuFamily.MALI, Enumsx2MobileProfile.gpuFamily(listOf("PanVK")))
    }

    @Test fun distinguishesPanvkFromProprietaryMali() {
        assertEquals(Enumsx2MobileProfile.MaliDriver.PANVK, Enumsx2MobileProfile.maliDriver(listOf("Mesa PanVK Mali-G610")))
        assertEquals(Enumsx2MobileProfile.MaliDriver.PANVK, Enumsx2MobileProfile.maliDriver(listOf("Panfrost")))
        assertEquals(Enumsx2MobileProfile.MaliDriver.PROPRIETARY, Enumsx2MobileProfile.maliDriver(listOf("ARM Mali-G57")))
        assertEquals(Enumsx2MobileProfile.MaliDriver.UNKNOWN, Enumsx2MobileProfile.maliDriver(listOf("Adreno 740")))
    }

    @Test fun panvkKeepsConservativeTileGpuDefaults() {
        val s = Enumsx2MobileProfile.apply(
            Settings(),
            Enumsx2MobileProfile.GpuFamily.MALI,
            mali = Enumsx2MobileProfile.MaliDriver.PANVK,
        )
        assertEquals("vulkan", s.output.renderer)
        assertEquals(2, s.graphics.gpuProfile)
        assertEquals(1, s.graphics.texturePreloading)
        assertFalse(s.graphics.disableShaderCache)
        assertTrue(s.display.coalesceRenderPasses)
        assertEquals(2, s.hwFixes.vsyncQueueSize)
    }

    @Test fun proprietaryMaliUsesMaliProfileWithoutPanvkFlag() {
        val s = Enumsx2MobileProfile.apply(
            Settings(),
            Enumsx2MobileProfile.GpuFamily.MALI,
            mali = Enumsx2MobileProfile.MaliDriver.PROPRIETARY,
        )
        assertEquals(2, s.graphics.gpuProfile)
        assertTrue(s.display.coalesceRenderPasses)
    }

    @Test fun detectsPowerVr() {
        assertEquals(Enumsx2MobileProfile.GpuFamily.POWERVR, Enumsx2MobileProfile.gpuFamily(listOf("PowerVR Rogue GE8322")))
        assertEquals(Enumsx2MobileProfile.GpuFamily.POWERVR, Enumsx2MobileProfile.gpuFamily(listOf("IMGTEC")))
    }

    @Test fun distinguishesPowerVrDriverVariants() {
        assertEquals(Enumsx2MobileProfile.PowerVrDriver.ROGUE, Enumsx2MobileProfile.powerVrDriver(listOf("PowerVR Rogue GE8322")))
        assertEquals(Enumsx2MobileProfile.PowerVrDriver.ROGUE, Enumsx2MobileProfile.powerVrDriver(listOf("PowerVR GE8320")))
        assertEquals(Enumsx2MobileProfile.PowerVrDriver.B_SERIES, Enumsx2MobileProfile.powerVrDriver(listOf("PowerVR B-Series BXE-4-32")))
        assertEquals(Enumsx2MobileProfile.PowerVrDriver.IMGTEC, Enumsx2MobileProfile.powerVrDriver(listOf("IMGTEC Vulkan")))
        assertEquals(Enumsx2MobileProfile.PowerVrDriver.GENERIC, Enumsx2MobileProfile.powerVrDriver(listOf("PowerVR GPU")))
        assertEquals(Enumsx2MobileProfile.PowerVrDriver.UNKNOWN, Enumsx2MobileProfile.powerVrDriver(listOf("Mali-G57")))
    }

    @Test fun rogueKeepsConservativeTileGpuDefaults() {
        val s = Enumsx2MobileProfile.apply(
            Settings(),
            Enumsx2MobileProfile.GpuFamily.POWERVR,
            powerVr = Enumsx2MobileProfile.PowerVrDriver.ROGUE,
        )
        assertEquals("vulkan", s.output.renderer)
        assertEquals(3, s.graphics.gpuProfile)
        assertEquals(1, s.graphics.texturePreloading)
        assertFalse(s.graphics.disableShaderCache)
        assertTrue(s.display.coalesceRenderPasses)
        assertEquals(2, s.hwFixes.vsyncQueueSize)
    }

    @Test fun powerVrSmoothModeProtectsCacheAndQueueDepth() {
        val s = Enumsx2MobileProfile.apply(
            Settings(),
            Enumsx2MobileProfile.GpuFamily.POWERVR,
            powerVr = Enumsx2MobileProfile.PowerVrDriver.B_SERIES,
            performance = Enumsx2MobileProfile.PerformancePolicy.BALANCED,
            framePacing = Enumsx2MobileProfile.FramePacingPolicy.SMOOTH,
        )
        assertFalse(s.graphics.disableShaderCache)
        assertEquals(1, s.graphics.texturePreloading)
        assertEquals(2, s.hwFixes.vsyncQueueSize)
        assertTrue(s.display.coalesceRenderPasses)
    }

    @Test fun powerVrLowLatencyStillAllowsSingleFrameQueue() {
        val s = Enumsx2MobileProfile.apply(
            Settings(),
            Enumsx2MobileProfile.GpuFamily.POWERVR,
            powerVr = Enumsx2MobileProfile.PowerVrDriver.ROGUE,
            framePacing = Enumsx2MobileProfile.FramePacingPolicy.LOW_LATENCY,
        )
        assertEquals(1, s.hwFixes.vsyncQueueSize)
    }

    @Test fun imgtecProfileDoesNotChangeOtherGpuFamilies() {
        val powerVr = Enumsx2MobileProfile.apply(
            Settings(),
            Enumsx2MobileProfile.GpuFamily.POWERVR,
            powerVr = Enumsx2MobileProfile.PowerVrDriver.IMGTEC,
        )
        val mali = Enumsx2MobileProfile.apply(
            Settings(),
            Enumsx2MobileProfile.GpuFamily.MALI,
            powerVr = Enumsx2MobileProfile.PowerVrDriver.IMGTEC,
        )
        assertEquals(3, powerVr.graphics.gpuProfile)
        assertEquals(2, mali.graphics.gpuProfile)
    }

    @Test fun unknownGpuStaysConservative() =
        assertEquals(Enumsx2MobileProfile.GpuFamily.UNKNOWN, Enumsx2MobileProfile.gpuFamily(listOf("Unknown GPU")))

    @Test fun appliesConservativeMobileDefaults() {
        val s = Enumsx2MobileProfile.apply(Settings())
        assertEquals("vulkan", s.output.renderer)
        assertEquals(1.0f, s.output.upscaleFloat)
        assertEquals("1280x720", s.output.screenResOverride)
        assertEquals(0, s.graphics.gpuProfile)
        assertEquals(1, s.graphics.texturePreloading)
        assertEquals(0, s.graphics.maxAnisotropy)
        assertFalse(s.graphics.disableShaderCache)
        assertTrue(s.display.coalesceRenderPasses)
        assertEquals(2, s.hwFixes.vsyncQueueSize)
        assertTrue(s.cpu.enableFastmem)
        assertTrue(s.cpu.vuAot)
    }

    @Test fun sustainedPolicyEnablesArm64PerformanceBaseline() {
        val s = Enumsx2MobileProfile.apply(
            Settings(),
            performance = Enumsx2MobileProfile.PerformancePolicy.SUSTAINED,
        )
        assertTrue(s.cpu.mtvu)
        assertTrue(s.cpu.vuAot)
        assertTrue(s.cpu.enableFastmem)
        assertFalse(s.graphics.disableShaderCache)
        assertEquals(2, s.hwFixes.vsyncQueueSize)
    }

    @Test fun balancedPolicyPreservesUserPerformanceChoices() {
        val base = Settings()
        val s = Enumsx2MobileProfile.apply(
            base,
            performance = Enumsx2MobileProfile.PerformancePolicy.BALANCED,
        )
        assertEquals(base.cpu.mtvu, s.cpu.mtvu)
        assertEquals(base.cpu.vuAot, s.cpu.vuAot)
        assertEquals(base.cpu.enableFastmem, s.cpu.enableFastmem)
        assertEquals(base.graphics.disableShaderCache, s.graphics.disableShaderCache)
        assertEquals(base.hwFixes.vsyncQueueSize, s.hwFixes.vsyncQueueSize)
    }

    @Test fun smoothFramePacingKeepsShaderCacheAndTwoFrameQueue() {
        val s = Enumsx2MobileProfile.apply(
            Settings(),
            performance = Enumsx2MobileProfile.PerformancePolicy.SUSTAINED,
            framePacing = Enumsx2MobileProfile.FramePacingPolicy.SMOOTH,
        )
        assertFalse(s.graphics.disableShaderCache)
        assertEquals(2, s.hwFixes.vsyncQueueSize)
    }

    @Test fun lowLatencyUsesSingleFrameQueue() {
        val s = Enumsx2MobileProfile.apply(
            Settings(),
            framePacing = Enumsx2MobileProfile.FramePacingPolicy.LOW_LATENCY,
        )
        assertEquals(1, s.hwFixes.vsyncQueueSize)
    }

    @Test fun smoothBalancedModeStillProtectsShaderCacheReuse() {
        val s = Enumsx2MobileProfile.apply(
            Settings(),
            performance = Enumsx2MobileProfile.PerformancePolicy.BALANCED,
            framePacing = Enumsx2MobileProfile.FramePacingPolicy.SMOOTH,
        )
        assertFalse(s.graphics.disableShaderCache)
    }

    @Test fun selectsVendorGpuProfiles() {
        assertEquals(1, Enumsx2MobileProfile.apply(Settings(), Enumsx2MobileProfile.GpuFamily.ADRENO).graphics.gpuProfile)
        assertEquals(2, Enumsx2MobileProfile.apply(Settings(), Enumsx2MobileProfile.GpuFamily.MALI).graphics.gpuProfile)
        assertEquals(3, Enumsx2MobileProfile.apply(Settings(), Enumsx2MobileProfile.GpuFamily.POWERVR).graphics.gpuProfile)
    }
}
