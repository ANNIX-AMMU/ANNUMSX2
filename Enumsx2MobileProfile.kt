package com.armsx2.enumsx2

import com.armsx2.config.Settings

/**
 * Pure ENUMSX2 target/profile logic.
 * Kept free of android.os.Build so it can be unit-tested on the JVM.
 */
object Enumsx2MobileProfile {
    enum class GpuFamily { ADRENO, MALI, POWERVR, UNKNOWN }
    enum class AdrenoDriver { TURNIP, FREEDRENO, QUALCOMM, UNKNOWN }
    enum class MaliDriver { PANVK, PROPRIETARY, UNKNOWN }
    enum class PowerVrDriver { ROGUE, B_SERIES, IMGTEC, GENERIC, UNKNOWN }
    enum class PerformancePolicy { BALANCED, SUSTAINED }
    enum class FramePacingPolicy { LOW_LATENCY, SMOOTH }

    private fun norm(value: String?): String =
        value.orEmpty().lowercase().replace("-", "").replace("_", "").replace(" ", "")

    private fun joined(values: Iterable<String?>): String =
        values.map(::norm).joinToString("|")

    fun matches(values: Iterable<String?>): Boolean {
        val value = joined(values)
        return value.contains("a67l") ||
            (value.contains("blu") && (value.contains("viewultra") || value.contains("ultra5g"))) ||
            value.contains("sc9863")
    }

    fun gpuFamily(values: Iterable<String?>): GpuFamily {
        val value = joined(values)
        return when {
            value.contains("adreno") || value.contains("freedreno") || value.contains("turnip") -> GpuFamily.ADRENO
            value.contains("mali") || value.contains("panvk") -> GpuFamily.MALI
            value.contains("powervr") || value.contains("rogue") || value.contains("imgtec") -> GpuFamily.POWERVR
            else -> GpuFamily.UNKNOWN
        }
    }

    fun adrenoDriver(values: Iterable<String?>): AdrenoDriver {
        val value = joined(values)
        return when {
            value.contains("turnip") -> AdrenoDriver.TURNIP
            value.contains("freedreno") -> AdrenoDriver.FREEDRENO
            value.contains("qualcomm") || value.contains("adreno") -> AdrenoDriver.QUALCOMM
            else -> AdrenoDriver.UNKNOWN
        }
    }

    fun maliDriver(values: Iterable<String?>): MaliDriver {
        val value = joined(values)
        return when {
            value.contains("panvk") || value.contains("panfrost") -> MaliDriver.PANVK
            value.contains("mali") || value.contains("arm") -> MaliDriver.PROPRIETARY
            else -> MaliDriver.UNKNOWN
        }
    }

    fun powerVrDriver(values: Iterable<String?>): PowerVrDriver {
        val value = joined(values)
        return when {
            value.contains("bseries") || value.contains("bxs") || value.contains("bxe") -> PowerVrDriver.B_SERIES
            value.contains("rogue") || value.contains("ge8") || value.contains("gm9") -> PowerVrDriver.ROGUE
            value.contains("imgtec") || value.contains("imagination") -> PowerVrDriver.IMGTEC
            value.contains("powervr") -> PowerVrDriver.GENERIC
            else -> PowerVrDriver.UNKNOWN
        }
    }

    fun apply(
        base: Settings,
        gpu: GpuFamily = GpuFamily.UNKNOWN,
        adreno: AdrenoDriver = AdrenoDriver.UNKNOWN,
        mali: MaliDriver = MaliDriver.UNKNOWN,
        powerVr: PowerVrDriver = PowerVrDriver.UNKNOWN,
        performance: PerformancePolicy = PerformancePolicy.SUSTAINED,
        framePacing: FramePacingPolicy = FramePacingPolicy.SMOOTH,
    ): Settings {
        val gpuProfile = when (gpu) {
            GpuFamily.ADRENO -> 1
            GpuFamily.MALI -> 2
            GpuFamily.POWERVR -> 3
            GpuFamily.UNKNOWN -> 0
        }

        // Turnip benefits from keeping pipeline/shader reuse enabled and avoiding aggressive
        // global hacks. Driver-specific renderer work can build on this explicit signal.
        val preload = when {
            gpu == GpuFamily.ADRENO && adreno == AdrenoDriver.TURNIP -> 1
            gpu == GpuFamily.MALI && mali == MaliDriver.PANVK -> 1
            gpu == GpuFamily.POWERVR && powerVr != PowerVrDriver.UNKNOWN -> 1
            else -> 1
        }

        // Keep framebuffer/readback pressure conservative on tile-based mobile GPUs.
        // Driver subtypes remain separately identifiable so later Vulkan workarounds can be
        // gated without leaking PowerVR fixes into Mali/Adreno or vice versa.
        val coalescePasses = when (gpu) {
            GpuFamily.MALI, GpuFamily.POWERVR -> true
            else -> true
        }

        val sustained = performance == PerformancePolicy.SUSTAINED
        val frameQueue = when (framePacing) {
            FramePacingPolicy.LOW_LATENCY -> 1
            FramePacingPolicy.SMOOTH -> if (sustained) 2 else base.hwFixes.vsyncQueueSize
        }
        val powerVrTileGpu = gpu == GpuFamily.POWERVR && powerVr != PowerVrDriver.UNKNOWN
        val keepShaderCache = sustained || framePacing == FramePacingPolicy.SMOOTH || powerVrTileGpu
        val powerVrQueue = if (powerVrTileGpu && framePacing == FramePacingPolicy.SMOOTH) 2 else frameQueue
        val powerVrPreload = if (powerVrTileGpu) 1 else preload

        return base.copy(
            cpu = base.cpu.copy(
                eeCycleRate = 0,
                eeCycleSkip = 0,
                mtvu = sustained || base.cpu.mtvu,
                vuAot = sustained || base.cpu.vuAot,
                recEE = true,
                recIOP = true,
                recVU0 = true,
                recVU1 = true,
                enableFastmem = sustained || base.cpu.enableFastmem,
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
                texturePreloading = powerVrPreload,
                maxAnisotropy = 0,
                fxaa = false,
                shaderChainEnabled = false,
                disableShaderCache = if (keepShaderCache) false else base.graphics.disableShaderCache,
                gpuProfile = gpuProfile,
            ),
            display = base.display.copy(
                hwRov = false,
                coalesceRenderPasses = coalescePasses,
            ),
            hwFixes = base.hwFixes.copy(vsyncQueueSize = powerVrQueue),
        )
    }
}
