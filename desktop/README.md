# Racoon GBA Desktop (experimental)

Native Rust Windows x64 frontend in the Racoon Android repository. The Android code is unchanged.
The emulator is **not** a replacement GBA implementation: it loads the same GBAX Libretro core revision used by Android PR #20, `cb32663034c1045008b22c63c3b853c0f1597010` from Techkron-star/mgba-android-extended.
Do not replace the DLL with upstream mGBA; GBAX extensions would be lost.

## Build and launch

Install Rust stable (x86_64-pc-windows-msvc), Visual Studio C++ Build Tools, and the pinned core DLL built by the Windows workflow.
From the repository root:

```powershell
cargo test --manifest-path desktop/Cargo.toml
cargo build --release --manifest-path desktop/Cargo.toml
```

Copy `mgba_libretro.dll` and its runtime DLLs next to `desktop/target/release/racoon-gba.exe`.
The Windows CI artifact packages the executable and core together. Extract the entire ZIP before launching.
No BIOS or ROM is distributed.

## Features in this first implementation

- Native egui/wgpu interface, CPAL audio, Gilrs gamepad support.
- Single GBA ROM or bounded single-ROM ZIP; keyboard and gamepad bindings.
- 1/2/4/8/16x fast-forward and an uncapped mode (bounded batches for UI responsiveness).
- Nearest/linear texture filtering, mute during fast-forward.
- GBAX CPU multiplier (next ROM), native rewind budget and 5/10/20s commands.
- Quick save/load, Android NEBSTATE GZIP read/write and raw/legacy state import.
- Battery save persistence and import; atomic file writes; per-ROM directories by CRC.

## Save transfer

Game data is under `%LOCALAPPDATA%\RacoonGBA\games\<rom CRC32>`.
Back up both devices first. Use the same ROM and exact core revision. Copy the Android
battery save (raw or gzip) via Import battery, then reopen the ROM. Copy the two
`gbax-<crc>.savx.0` and `gbax-<crc>.savx.1` files with both emulators closed into the
per-ROM directory. Use Import state for matching state files. Android backup ZIP
is not automatically imported. SAVX and battery/state are distinct; never overwrite
either live. Rewind cannot cross persistence fences.

## Validation pending

CI compilation, Windows device launch, audio pacing, gamepad mapping, Android state
roundtrip and real Unholy/Genesis GBAX boot must be verified. Native rewind availability
is not exposed by the core, so commands are reported as requests, not successes.
No CRT/LCD shaders, Zstd, or full Android backup ZIP interoperability yet.
The frontend keeps the existing Libretro ABI; compact files use GZIP/NEBSTATE for
cross-device compatibility rather than changing the on-disk format.

The root project is GPL; retain its license and corresponding core source when distributing.
