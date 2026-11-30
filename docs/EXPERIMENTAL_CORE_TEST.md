# ANNUMSX2 Experimental Test — Core Update

Status: EXPERIMENTAL TEST. This is a targeted forward-port, not a full replacement
with PCSX2 master and not a stable release.

Branch: experimental/core-20261130
Baseline: ANNUMSX2 d908480a8b3fc8c615cae786ba581c223cbe6573
Core comparison: the baseline pcsx2/common/3rdparty/cmake content already matches
ARMSX2 c727c2d13c973a8144cf5abfb553b060d0c90d01, apart from fork support URLs.

## Core changes

1. PCSX2 cddc48935ccdc8bfe37443707fd9052d203fbe95 — Vif-JIT: Correct mask reg
   base offset. The x64 SSE unpacker now calculates its mask offsets from the
   same table base loaded into the generated address register. This prevents
   masked UNPACK operations from reading before the table.
   https://github.com/PCSX2/pcsx2/commit/cddc48935ccdc8bfe37443707fd9052d203fbe95
2. PCSX2 2076d329bd49101987ab2682270d7afcfe79d876 — GS:HW: Add argument to
   TryGSMemClear() to indicate that it should not update the texture cache.
   Ported to the fork's renderer: the forced clear path preserves cached render
   targets instead of invalidating them. Existing callers keep the old default.
   https://github.com/PCSX2/pcsx2/commit/2076d329bd49101987ab2682270d7afcfe79d876

The x64 JIT correction applies to Intel/AMD builds. The graphics clear fix is in
the shared hardware renderer. The fork's ARM64 JIT and mobile optimizations are
retained. App IDs, signing settings and save-state formats are unchanged.

## Experimental distribution

Windows x64 multi-ISA package; 32-bit x86 remains unsupported by the core.
The title bar and About/version display say ANNUMSX2 Experimental Test.
The ZIP filename, CI artifact and GitHub prerelease all say Experimental Test.
Release tags use experimental-core-20261130-<commit>, so the normal stable and
nightly update selectors do not offer this test to other users. This test build
uses explicit manual prerelease downloads, not the normal automatic updater.
The test ZIP includes this document and a SHA-256 checksum is published beside it.

The release job only runs after the Windows build and packaging checks pass. It
publishes a prerelease with make-latest disabled; it does not relabel a stable
release. Until that job succeeds, no downloadable experimental build is claimed.

## Validation

Completed locally: the production doMaskWrite method is compiled against a
checked SSE emitter model and tested against an independent scalar VIF lane
oracle over 1,792 cycle/mask combinations. Restoring the old mask base must fail
the same test. This checks generated address semantics, not hardware JIT execution.

CI: repeat the regression test with the Windows x64 compiler; compile the full
emulator and renderer; verify AMD64 PE headers for app/updater, runtime presence,
ZIP integrity and SHA-256. Build success is not a gameplay compatibility result.

Manual testing still required: masked VIF UNPACK game scenes, forced-clear scenes
with Direct3D/Vulkan/OpenGL, texture-cache behavior, representative games on Intel
and AMD CPUs, save/load, renderer switching, and comparison with the normal build.
Keep ordinary game memory cards and configuration backed up during testing.
