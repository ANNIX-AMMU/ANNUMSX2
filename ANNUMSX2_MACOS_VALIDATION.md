# ANNUMSX2 macOS Apple Silicon Validation

Patch 7 treats the existing ARMSX2 macOS ARM64 build as the canonical implementation and adds an ANNUMSX2-specific smoke gate rather than forking platform code.

## What the smoke gate validates

- CMake configures an ARM64 Release build on macOS.
- The shared ARM64 EE/IOP/VU recompilers compile.
- The Qt application bundle builds.
- GSRunner builds.
- Unit tests run.
- Recompiler tests run again with `ARMSX2_FORCE_DUAL_MAP=1` to exercise Darwin W^X dual-map behavior.
- The app is ad-hoc signed when release signing credentials are unavailable.
- A macOS ARM64 artifact is produced.

## Trigger

The workflow can be started manually and runs for pull requests that change the shared core, Qt frontend, CMake configuration, or macOS workflow.

Workflow: `.github/workflows/annumsx2-macos-smoke.yml`

## Acceptance target

Patch 7 is considered validated when the smoke workflow completes successfully and the produced app bundle launches on Apple Silicon, reaches the BIOS/game selection path, accepts controller input, and produces audio without a platform-specific crash.

Runtime BIOS/game validation still requires user-provided legally dumped BIOS and game media and is intentionally not bundled into CI.

## Follow-up

After this build gate is green, platform-specific fixes should remain behind Apple/macOS guards where necessary. iOS work should reuse the shared Darwin/JIT/W^X infrastructure instead of duplicating it.
