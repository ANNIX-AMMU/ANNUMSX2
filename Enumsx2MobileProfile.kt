package com.armsx2.enumsx2

import com.armsx2.config.Settings

/**
 * Pure ENUMSX2 target/profile logic.
 * Kept free of android.os.Build so it can be unit-tested on the JVM.
 */
object Enumsx2MobileProfile {
    enum class GpuFamily { ADRENO, MALI, POWERVR, UNKNOWN }

    private fun norm(value: String?): String =
        value.orEmpty().lowercase().replace("-", "").replace("_", "").replace(" ", "")

    fun matches(values: Iterable<String?>): Boolean {
        val joined = values.map(::norm).joinToString("|")
        return joined.contains("a67l") ||
            (joined.contains("blu") && (joined.contains("viewultra") || joined.contains("ultra5g"))) ||
            joined.contains("sc9863")
    }

    fun gpuFamily(values: Iterable<String?>): GpuFamily {
        val joined = values.map(::norm).joinToString("|")
        return when {
            joined.contains("adreno") || joined.contains("freedreno") || joined.contains("turnip") -> GpuFamily.ADRENO
            joined.contains("mali") || joined.contains("panvk") -> GpuFamily.MALI
            joined.contains("powervr") || joined.contains("rogue") || joined.contains("imgtec") -> GpuFamily.POWERVR
            else -> GpuFamily.UNKNOWN
        }
    }

    fun apply(base: Settings, gpu: GpuFamily = GpuFamily.UNKNOWN): Settings {
        val gpuProfile = when (gpu) {
            GpuFamily.ADRENO -> 1
            GpuFamily.MALI -> 2
            GpuFamily.POWERVR -> 3
            GpuFamily.UNKNOWN -> 0
        }

        return base.copy(
            cpu = base.cpu.copy(
                eeCycleRate = 0,
                eeCycleSkip = 0,
                mtvu = true,
                vuAot = true,
                recEE = true,
                recIOP = true,
                recVU0 = true,
                recVU1 = true,
                enableFastmem = true,
                vuNeonFusions = true,
                vuDeferredWrites = false,
                vuSkipStallSim = false,
            ),
            output = base.output.copy(
                renderer = "vulkan",
                upscaleFloat = 1.0f,
                hwScaler = 1,
                screenResOverride = "1280x720",
            ),
            graphics = base.graphics.copy(
                accurateBlendingUnit = 1,
                texturePreloading = 1,
                maxAnisotropy = 0,
                fxaa = false,
                shaderChainEnabled = false,
                disableShaderCache = false,
                gpuProfile = gpuProfile,
            ),
            display = base.display.copy(
                hwRov = false,
                coalesceRenderPasses = true,
            ),
            hwFixes = base.hwFixes.copy(vsyncQueueSize = 2),
        )
    }
}
