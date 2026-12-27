# Changelog

## 1.0.0
- Initial release for Minecraft 1.21.1 on NeoForge.
- Native Rust backend using `lz4_flex` and `zlib-rs` for off-heap chunk and light compaction, `.mca` region I/O, network compression, gamma-correct mipmaps, persistent pack miss cache, and OS memory trimming, with pure-Java fallback.
- Adaptive G1GC heap uncommit and `SoftMaxHeapSize` control respecting user JVM flags.
- Parallel JEI search indexing with deferred tooltip tree loading and an O(1) inverted recipe index.
- Iris and Oculus shadow-pass culling for nametags, particles, distant items, signs, and far chests or decorations.
- Auto-compatibility detection for 30+ optimization mods, in-game config screen in English and Spanish, and `/rustr` and `/rustrc` commands.
