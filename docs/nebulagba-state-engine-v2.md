# Nebula State Engine 2.0 — first integration

- Native core writes existing sparse GBAXST01 directly into caller-owned Libretro storage; v1 fixed-size ABI is unchanged.
- Disk state v2 is GZIP-wrapped NEBSTATE + exact length-prefixed GBAXST01 payload, without unused zero padding. The reader accepts old padded states and expands v2 into the fixed-size array. Older app builds cannot load new compact states; no existing files are rewritten merely by reading them.
- Compression and file IO already run on Dispatchers.IO. Gameplay is still blocked during explicit state operations; background write queue and LZ4/Zstandard need separate measured implementation.
- Native rewind at fast-forward uses emulated frames; 5/10/20 seconds retain previous memory and SAVX fences. Conventional frontend rewind remains 1x. Native history duration feedback is not yet exposed.
- ZIP recognition: one .gba (case insensitive), up to 128 MiB, nested folders and extra files allowed, bounded stream scan and CRC validation, safe cache path. Multiple ROMs rejected. No 7z/RAR support or external Open With intent.
- Sources: RetroArch state_manager.c (delta rewind), Dolphin Source/Core/Core/State.cpp (LZ4 and worker), upstream mGBA src/core/rewind.c. These inform design; no copied implementation.
- Tests: Android JVM compact round-trip, malformed old state, ZIP scan/extraction, ambiguous entry and traversal. Native Libretro tests in pinned core. Android device QA still required.
