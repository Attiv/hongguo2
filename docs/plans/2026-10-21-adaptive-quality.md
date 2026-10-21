# Adaptive highest-quality discovery implementation plan

**Goal:** Replace per-version-only highest-quality hooks with automatic, validated discovery across host updates, preserving native state, silent automatic selection and manual feedback.

**Architecture:** The user approved automatic structural identification with verified mapping fallback. Scan host DEX using SDK type/signature/call references, not obfuscated names or version numbers. Correlate controller field reads/writes to identify the native apply method, engine and manual marker. Cache only validated unique results under a fingerprint covering base/split APK DEX CRCs and discovery schema. Reject ambiguity; retain the existing playback gates and native selection helper. No global toast suppression, guessed boolean fields, forced 1080P, or video-layout changes.

**Tech stack:** Kotlin, dexlib2 2.5.2 (pure Java, no native ABI loading), libxposed 102, JUnit/Robolectric, Gradle, physical RMX3800.

## Scope and evidence

- Baseline `develop`: `7dcaaee`, including reader-font support; unrelated untracked `thinking-effort-loaded.json` must remain untouched.
- Work in ignored `.worktrees/adaptive-quality` on `feat/adaptive-quality`, then fast-forward `develop` after verification.
- Available reference APKs: CN 7.3.7.32, 7.3.9.32. Device now runs CN 7.4.1.32, with no mapping in source. Test only serial `f7f3d93c`; another connected device is out of scope.
- Native entry contract: controller holds TTVideoEngine; model methods configure resolution / set VideoModel; a `(Resolution)->void` method calls `configResolution`, writes controller resolution and a boolean subsequently read by `onVideoStreamBitrateChanged(Resolution,int)`.

## Execution

1. Verify baseline tests. Add dexlib2, then real DEX fixtures with renamed classes/methods/fields. Write failing tests for discovery, ambiguous/malformed input, cache invalidation, runtime validation and fallback isolation.
2. Implement a streaming-per-DEX scanner. Filter by SDK field/callback signatures before inspecting instructions. Require a unique coherent native apply/engine/resolution/marker chain and model entry points. Do not initialize arbitrary host classes.
3. Implement APK fingerprinting, cache serialization/revalidation and known-version-only fallback. Cache misses and invalid cache must rescan. Empty/ambiguous results must not install guessed legacy hooks on an unknown version.
4. Wire resolver into highest-quality initialization without changing feature gates, supported-resolution ranking, per-model selection or the silent native helper. Add diagnostic source/timing; hook exact validated VideoModel overloads only.
5. Run unit tests, real APK discovery checks for all three versions, existing layout/font checks, debug build, lint and whitespace checks. Check signing certificate, update in place, test default quality across episodes plus manual 720P feedback and cache hit on restart.
6. Record results/limits, commit, fast-forward and push `develop`. Keep unrelated work and the original stash intact.

## Sources

- dexlib2 API/implementation: https://github.com/JesusFreke/smali/tree/v2.5.2/dexlib2
- Exact reference extraction and call/field data are checked against local APKs, not inferred from version strings.

## Validation

- Baseline: 33 tests passed. Final suite: 65 tests, zero failures/errors/skips with private APK checks enabled. Eight source wiring/layout checks pass. `:app:testDebugUnitTest :app:assembleDebug :app:lintDebug` and `git diff --check` pass. Lint: 82 warnings, zero errors; existing deprecation warnings remain.
- Real APK scans, without consulting version mappings, identify 7.3.7.32 `l35.w.q` / `f,i`, 7.3.9.32 `e65.w.r` / `f,i`, and previously unmapped 7.4.1.32 `j65.x.V` / `O,R`. Complete model descriptors, engine `h` and proven true/false manual marker `c` are retained. Desktop scan times were approximately 1.6–2.0 seconds per APK.
- Independent read-only review findings were fixed and regression-tested: exact overload descriptors survive cache/installation; marker values are proven with control-flow must-constant analysis (unknown exception paths rejected); the cold buffer captures before SDK calls, handles in-flight completion atomically, invalidates recycled models and preserves manual choices. Explicit feature enabling still applies remembered highest after manual cold cancellation. No remaining Important review findings.
- Device CN 7.4.1.32: matching certificate verified; in-place installation succeeded without uninstalling or clearing app data. Background cold discovery logged `source=dex`, 12999ms while the phone was dozing, followed by verified `j65.x.V` installation. Restart logged `source=cache`, 120ms. This is background work, not UI-thread scanning.
- On the final installed build, native menus selected 1080P on episode 1 and again on episode 2 after a manual downgrade to 720P. Manual downgrade displayed the normal native 720P banner. Runtime logs show repeated native `V(1080p)` and successful silent selection; no 7.4.1.32 mapping was added.
- Device UI validation was stopped at the user's request after these checks. A reservation accidentally triggered while navigating the changing home feed was immediately cancelled and the cancellation confirmed. No user/module configuration or font files were deliberately changed.
- Limits: no universal-future-version promise; replacing the SDK or restructuring semantics may require updates. Callback exception paths whose marker values cannot be proven are rejected. First-model handoff/manual-cancellation/off-state scenarios are covered by unit tests; a fresh-cache first-playback replay was not conclusively observed on-device (initial cold scan occurred behind the lock screen). Actual decoded-frame dimensions were not measured.
- APK: `app/build/outputs/apk/debug/app-debug.apk` in this worktree. Test/build/device logs, reference APKs and screenshots are ignored under `build/adaptive-quality/`; no host APK or private device data is committed. Bundled dependency notices are included in APK assets.
