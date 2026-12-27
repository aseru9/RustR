# RustR

Performance, memory, and loading optimization mod for Minecraft 1.21.1 on NeoForge, written in Java 21 with a native Rust library using `lz4_flex` and `zlib-rs`.

All default settings preserve vanilla gameplay, mob farms, redstone timing, and visual fidelity including Fancy leaves.

## Features

- **Native Rust backend**: off-heap LZ4 compression for idle chunk palettes and light layers, `zlib-rs` compression and decompression for `.mca` region files and large network packets, gamma-correct texture mipmaps, instance-local LZ4 pack miss cache, and OS memory trimming via `malloc_trim` on Linux and exit/manual working-set trim on Windows. Falls back to pure Java automatically if a platform binary is unavailable.
- **G1GC memory tuning**: enables concurrent periodic heap uncommit using `G1PeriodicGCInterval=30000`, `MinHeapFreeRatio=20`, and `MaxHeapFreeRatio=35`, paired with adaptive `SoftMaxHeapSize` that expands during exploration and shrinks back when idle. Any explicit G1GC flags passed by the user are never overwritten.
- **Startup and JEI loading**: builds JEI search indexes in parallel and defers the tooltip tree until `$` search is used, while respecting JEI's configured tooltip search mode. Includes an O(1) inverted recipe index, lazy DataFixer, RecipeBook, and CreativeSearch, parallel class preloading, and adaptive singleplayer chunk streaming.
- **Client rendering and shaders**: Iris and Oculus shadow-pass culling for nametags, particles, distant items and XP orbs, signs, and far chests or decorations; per-frame entity lightmap cache; sky, fog, and lightmap caching; distant sign, item-frame, and particle culling; optional hidden leaf face culling, disabled by default; and real average and 1% low FPS tracking.
- **Mod compatibility**: automatically disables overlapping mixins when mods such as Sodium, Iris, Lithium, FerriteCore, ModernFix, ImmediatelyFast, MoreCulling, EntityCulling, C2ME, Noisium, ScalableLux, AsyncParticles, Krypton, Clumps, FastWorkbench, FastFurnace, FastSuite, AllTheLeaks, BadOptimizations, Dynamic FPS, FPS Reducer, or VulkanMod are installed. Individual mixins can also be disabled via `config/rustr-mixins.properties`.

## Benchmarks

Measured from `latest.log` on Minecraft 1.21.1 NeoForge modpacks that already include ModernFix, FerriteCore, Lithium, Sodium, Iris, and AllTheLeaks.

### All the Mods 10 - 540 mods, 8 GB client / 10 GB server

| Metric | Without RustR | With RustR | Diff |
| :--- | :---: | :---: | :---: |
| Game startup | 137.13 s | 122.75 s | -14.38 s / -10.5% |
| JEI search index | 17.77 s | 1.76 s | -16.01 s / 10.1x |
| JEI total startup | 47.32 s | 31.45 s | -15.87 s / -33.5% |
| Menu to in-game | 105.65 s | 82.46 s | -23.19 s / -22.0% |
| Launch to playable | 242.78 s | 205.21 s | -37.57 s / -15.5% |
| Client RAM | ~6.5-7.5 GB committed | 4.73 GB used / 5.56 GB committed, SoftMax 6.16 GB | ~1.1-2.0 GB less |
| Dedicated server RAM, 507 mods | unbounded 10 GB | 2.80 GB used / 3.65 GB committed, SoftMax 4.23 GB, 0 Full GC | 2,172 sections in LZ4 |

### All the Mods 10: To the Sky - 350+ mods, 8 GB heap

| Metric | Without RustR | With RustR | Diff |
| :--- | :---: | :---: | :---: |
| Game startup | 83.96 s | 68.18 s | -15.78 s / -18.8% |
| JEI search index | 7.79 s | 0.66 s | -7.13 s / 11.8x |
| JEI total startup | 33.14 s | 23.20 s | -9.94 s / -30.0% |
| Menu to in-game | 49.74 s | 40.73 s | -9.01 s / -18.1% |
| Launch to playable | 133.70 s | 108.91 s | -24.79 s / -18.5% |
| Client RAM | ~5.5-6.0+ GB | 2.85-3.42 GB used / 3.81 GB committed, SoftMax 3.75 GB | ~2.0-2.5 GB less |

## Commands

Use `/rustr` on server or integrated server, and `/rustrc` on client. On dedicated servers, `audit`, `test`, `settings`, and `trim` require OP level 2.

| Command | Description |
| :--- | :--- |
| `/rustr status` | Backend status, hardware tier, LZ4 stats, mipmaps, network, and chunks |
| `/rustr mem` | Heap used, committed, max, SoftMax, off-heap saved, and trim count |
| `/rustr report` | Single-line summary with RAM, LZ4, FPS, 1% low, and nearby entities |
| `/rustr audit` | JVM flag check and top 3 entity-heavy chunks |
| `/rustr test` | Runs 5 native self-tests and writes a diagnostic log to `logs/` |
| `/rustr settings [key\|reset] [value\|default]` | View, change, or reset config values live with tab completion |
| `/rustr trim` | Manual memory cleanup |
| `/rustr compat` | Lists auto-disabled mixins and the mod handling each one |

## Manual mixin overrides

Create `config/rustr-mixins.properties` to disable specific mixins:

```properties
disabledMixins=HiddenLeafCullMixin,ParticleDistanceCullMixin
```

## Building

Requires Java 21 and Cargo with Rust stable.

```bash
cd native && cargo build --release
cd .. && ./gradlew compileJava jar
```

Multi-platform universal JARs for Windows x64, Linux x64/ARM64, and macOS ARM64/x64 are built through `.github/workflows/build-natives.yml`.

## License

LGPL-3.0. See [LICENSE](LICENSE).
