# ANNUMSX2 Branding Guide

## Public identity

**ANNUMSX2**  
<small>community fork</small>

The product name is ANNUMSX2. User-facing UI, package labels, release artifacts, launcher names, About/branding surfaces, and Apple bundle presentation should use ANNUMSX2.

The secondary branding line is exactly:

`community fork`

Render it below ANNUMSX2 in a smaller, lower-emphasis type size wherever a two-line brand lockup is available.

## Compatibility rule

Do not mechanically rename internal ARMSX2/PCSX2 C++, CMake, Kotlin/Java namespaces, exported targets, JIT symbols, compatibility keys, or upstream protocol identifiers. Those are implementation interfaces, not visible branding, and mass-renaming them creates unnecessary merge/build risk.

## Platform identity

- Android regular label: `ANNUMSX2`
- Android nightly label: `ANNUMSX2 Nightly`
- Android subtitle resource: `community fork`
- iOS/iPadOS display name: `ANNUMSX2`
- iOS bundle ID default: `com.annumsx2.ios`
- Mac Catalyst bundle ID default: `com.annumsx2.macos`
- Debian package display name: `ANNUMSX2`
- Release artifacts: prefix with `ANNUMSX2`

## UI lockup

Preferred visual hierarchy:

```
ANNUMSX2
community fork
```

The subtitle should be visibly smaller than the ANNUMSX2 wordmark. Do not capitalize it as “Community Fork” in the primary lockup.


## Developer Thanks

The About/Credits surface should include a visible **Developer Thanks** section.

Preferred copy:

> Thank you to the ANNUMSX2 community contributors and to the ARMSX2 and PCSX2 developers whose work makes this community fork possible.

Follow it with:

> Built on ARMSX2 and PCSX2. Please support and credit the upstream projects and contributors.

Keep upstream copyright/license notices intact. Fork branding must not remove or obscure attribution required by upstream licenses.
