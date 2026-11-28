# NebulaGBA frontend migration — bootstrap

Lemuroid provides the Android frontend (library, Compose settings, controls, game menu and fast-forward). LibretroDroid loads our own ARM64 mGBA fork, built from exact commit 4e03f51c4fb3ee53be4ee82f828785c79ddd14d6 (GBAX SDK). The freeDynamic debug APK bundles libgbax_libretro_android.so. Keep CoreID.MGBA's existing stable coreName for internal preferences but use a distinct library filename and display name. If the bundled core is missing, fail explicitly rather than downloading stock mGBA. Other cores retain Lemuroid's normal updater. This initial build targets arm64 only; no Play/bundle variants are supported in this phase. New package com.techkron.nebulagba.debug isolates original app data and signing. Keep upstream licenses/credits.

**Experimental, not ready for real GBAX saves.** Native GBAX tests were successful in the previous SDL app, not in this frontend. Libretro integration needs explicit SAVX sidecar attachment because frontend SRAM management currently differs from the native mGBA loadSave path. Sparse extended states have variable serialized size; LibretroDroid's buffer allocation, state limits and frontend compression must be audited and tested. CPU multiplier is not yet exposed through core options; current default 1x. Lemuroid's normal fast-forward is separate. Test ordinary GBA ROM first with disposable saves, then SDK diagnostic. Do not use important saves until the full bridge is verified. No existing saves are automatically migrated. CI validates ARM64 native library exports and APK packaging only, not runtime behavior.

Next: implement Libretro SAVX and stable content identity, bounded serialization contract, CPU options, and actual frontend regression. Do not publish release tags until validated.

## Phase 2 — validated Libretro bridge

The Android workflow now pins a0c908fc5ac175220ba2cf041518cf9c5b34ea35 (native Libretro regression passed). Lemuroid already passes its private external savesDirectory to GLRetroViewData. The bridge opens two CRC-keyed SAVX sidecars there. The GBA core options expose 1x/2x/4x/8x compute profiles with restart required, separate from frontend fast-forward; stock ROMs remain at native timing. Existing original ROM saves are not migrated. This is still experimental: Android runtime, heap pressure during save states (~64.4 MiB per buffer before copies), real UI option application and durable save behavior need physical testing. StatesManager uses atomic GZIP files; no claim that full-size buffers fit every device. Use disposable saves. Exact-ROM CRC prevents migration between changed ROMs. Fixed inherited GameInteractor formatting reported by Checkstyle; full check still pending.

## Phase 3 — settings compatibility hotfix

Device report: regular gameplay works; opening settings fails with “List is empty.” Confirmed source-level mismatch: GBAX mGBA advertises numeric mgba_frameskip values 0..10, but original Lemuroid whitelist only contained disabled/auto. The intersection was empty and the Compose screen called first(). Use the core's actual numeric choices (0 = off), normalize legacy variable descriptions, omit unsupported/empty option lists before sending to both mobile and TV menus, and select a valid default. Regression JVM tests cover numeric frameskip, mismatched metadata, current-value fallback and malformed descriptions. No changes to ROM, BIOS, saves, app identity or native core pin. Device retest remains necessary; without the full Android stack trace other causes cannot be excluded.

## Phase 4 — GBA extra controls

The bundled core is pinned to d0d434fd10a014237d2901c71e6957d9ada6fd60 (native turbo PR #13, CI pending). GBA X/Y are independent A/B rapid-fire inputs, frame-synchronous, selectable nominal 5/10/15/30 Hz; default 15 Hz. Normal A/B remain independent. On pause, layout change, or hiding extras the frontend releases both turbo inputs. Touch settings keep extra buttons enabled by default, per orientation; disabling returns to the original two-button dial. A compact overlay at top center contains a persistent slot 1 save/load and fast-forward toggle (1x ↔ configured speed). GBA speed defaults to 3x, selectable 2..8 in global and in-game settings, shared with menu and controller shortcuts. Other systems retain 2x. The toolbar uses the existing persistent state manager; Save 1 overwrites slot 1. Android device verification is pending: check narrow/landscape layouts, simultaneous controls, fast-forward audio and memory costs of GBAX save states. No existing save migration or ROM changes.

## Phase 5 — Display settings

Mobile game orientation uses Android's full sensor by default, or sensor-locked portrait/landscape. Global preference in general settings; per-ROM override in game options can inherit, auto, portrait or landscape. The key hashes the indexed file URI (renaming/moving a ROM may lose its override). Apply on returning to gameplay and when the menu opens; use existing configChanges to retain the game activity on rotation. Main library and TV are unaffected. Existing global shader filter is also accessible in-game and reapplied after a rendered frame on resume; HD mode retains priority. Android may override requested orientation in some multi-window/large-screen modes. Unit tests for resolution and ROM key separation; device rotation and shader changes remain to be tested. No changes to core or saves.


## Genesis initial-world cache

The bundled core is pinned to e06ebc4d2c3002a7189dc1e4242b5f80c381240b. It tracks
host-only dirty pages so read-only generated world data does not require a full
RAM comparison during each rewind capture. Byte-exact validation remains for
modified pages; disk/state formats and SDK capabilities are unchanged. Native
SDK, persistence, legacy, rewind, and a 32 MiB cache regression pass. Desktop
capture timing is not an Android latency claim.

Use a ROM built with `make GBAX=1` from Unholy’s Genesis intro-world branch.
A new save prepares its eligible land routes while Birch presents Lotad.
A continue rebuilds the disposable cache once; map entry uses prepared edits.
World identity lives in the ROM’s standard save extension, independent from
frontend savestates. Back up disposable tests consistently and verify cold
route entry, revisits, save/load, rotation, 1×/3× and rewind on the device.
No frontend setting is required to enable Genesis and no BIOS change is needed.
