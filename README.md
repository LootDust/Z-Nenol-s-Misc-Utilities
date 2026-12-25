# Z'Nenol's Misc Utilities (ZMU)

**English** | [简体中文](docs/README-zh.md)

A small NeoForge 1.21.1 utility mod for modpacks: a datapack-friendly world-generation field,
robustness fixes for mod resource packs, and a few optional compatibility patches.

Everything is implemented as Mixins and gated by config switches. Compatibility patches only apply
when the target mod is installed.

## Requirements

| Component | Version / notes |
| --- | --- |
| Minecraft | 1.21.1 |
| NeoForge | 21.1.267 or newer (21.1.x) |
| Java | 21 |
| Optional compat | Paucal, Hex Casting, EMI (needed by the REMI patch), REMI |

## Features

### World generation: `lava_sea_level`

Vanilla 1.21.1 hard-codes the lava fluid level at `-54` inside
`NoiseBasedChunkGenerator.createFluidPicker` (both the lava `FluidStatus` and the
`Math.min(-54, seaLevel)` guard). Once a datapack lowers `min_y` (for example to `-384`), that
constant makes every air pocket below `-54` lava, and deep oceans that reach below `-54` touch the
lava and form obsidian planes.

ZMU makes the level data-driven with an optional integer field next to `sea_level` in any
`worldgen/noise_settings` entry:

```json
{
  "sea_level": 63,
  "lava_sea_level": -344,
  "noise": { "min_y": -384, "height": 1280 },
  "noise_router": { },
  "surface_rule": { }
}
```

Semantics:

- **Absolute Y**, same as `sea_level`. When omitted, the vanilla value `-54` is used.
- The fluid picker still uses `y < min(lava_sea_level, sea_level)`, so a `lava_sea_level` above
  `sea_level` is effectively clamped by `sea_level`.
- Only the **noise chunk generator's fluid picker** is affected. The `lava_level` inside
  `configured_carver` (`cave` / `canyon`) is a separate system and is not changed.
- Applies to every noise-settings entry; entries without the field behave exactly as vanilla.
- The field round-trips through the registry codec (datapack load and client sync). It is encoded
  only when explicitly present.
- Without ZMU the field is just an unknown key: vanilla ignores it and the lava level is `-54`
  again.

Config switch: `mixin.vanilla.lava_sea_level` (default `true`). Restart required.

Implementation notes: `NoiseGeneratorSettings` is a record, so its component list is left untouched.
`NoiseGeneratorSettingsMixin` replaces `DIRECT_CODEC` / `CODEC` at the end of `<clinit>` with a
copy that reads the optional field; the decoded value is kept in an identity-keyed side table
(`worldgen.LavaSeaLevel`) and is not part of the record's `equals` / `hashCode`.
`NoiseBasedChunkGeneratorMixin` reimplements `createFluidPicker` with that value.

### World generation: `zmu:rock_band` carver

`zmu:rock_band` is a registered `WorldCarver` type that paints 3D rock bodies (blocks) instead of
carving air. ZMU adds no carver to any biome by itself; everything is data-driven.

1. Define a configured carver in `data/<ns>/worldgen/configured_carver/<id>.json` with
   `"type": "zmu:rock_band"` and a `config`:

   ```json
   {
     "type": "zmu:rock_band",
     "config": {
       "targets": [
         { "target": { "predicate_type": "minecraft:tag_match", "tag": "mypack:rock_targets" },
           "state": { "Name": "minecraft:granite" } }
       ],
       "noise": { "firstOctave": -5, "amplitudes": [1.0, 1.0, 1.0, 1.0] },
       "shape": "blob",
       "threshold": 0.42,
       "xz_scale": 1.0, "y_scale": 1.0,
       "sample_step": 4,
       "min_y": -256, "max_y": 220,
       "seed": 101
     }
   }
   ```

   - `targets`: vanilla `RuleTest` + `BlockState` list — the same codec as ore features. Types:
     `tag_match`, `block_match`, `blockstate_match`, `always_true`, `random_block_match`,
     `random_blockstate_match`. The first target that matches the current block gives the
     replacement state; no match leaves the block untouched.
   - `noise`: `NormalNoise` parameters (`firstOctave`, `amplitudes`); `xz_scale` / `y_scale` /
     `seed` tune the sampling.
   - `shape`: `blob` (noise > `threshold`, cheese-like bodies), `sheet` (|noise| < `threshold`,
     thin 3D bands; `threshold` is the half thickness) or **`vein`** (|noise| < `threshold` AND
     |noise2| < `threshold`: the intersection of two independent sheet fields → a network of
     thickened 3D curves). The second field (`noise2()`) uses the same `noise` parameters and the
     optional `seed2`, or `seed ^ 0x9E3779B97F4A7C15L` when absent. The first field is sampled on
     the whole lattice; the second field and the mask are sampled **lazily** (v0.33): only a cell
     whose first-field corner range can straddle (-threshold, threshold) asks for its 8 second-field
     corners, and only a cell that also passes the second field asks for the mask corners. Values
     are memoized per chunk/thread and use exactly the same coordinates/scaling as an eager lattice,
     so results are unchanged. A cell is pruned when a corner range cannot straddle
     (-threshold, threshold). Optional `mask_noise` (another `NoiseParameters`), `mask_threshold`
     and `mask_seed` add a rarity mask: `vein` additionally requires `mask(noise) > mask_threshold`
     (typically a low-frequency noise; cell-pruned by the max corner value).
   - `sample_step` (must divide 16, default 4), `min_y`, `max_y`: sampling lattice and vertical range.
   - `biomes` (optional): biome HolderSet — a biome id, a list of ids, or a `#tag`. When present the
     carver only applies to blocks whose biome is in the set. The noise lattice is always sampled
     with real values; with `sample_step: 4` and a `min_y` that is a multiple of 4, whole lattice
     cells are skipped using an in-chunk quart biome lookup, and every written block gets an exact
     in-chunk biome check. Data packs use it for biome-specific rock bands.
2. Attach it to biomes with a `neoforge:add_carvers` biome modifier
   (`biomes`, `carvers`, `step: "air"`).
3. If the same data pack may be loaded without ZMU, guard both the configured carver and the biome
   modifier with a NeoForge condition at the root of the JSON:

   ```json
   "neoforge:conditions": [ { "type": "neoforge:mod_loaded", "modid": "zmu" } ]
   ```

   NeoForge 1.21.1 applies conditions to datapack registry entries (`worldgen/configured_carver`,
   `neoforge/biome_modifier`, ...); the entry is skipped when ZMU is absent.

The carver runs in the CARVERS stage — after surface rules, before features — and writes with
`chunk.setBlockState(pos, state, false)`. It samples the noise on a coarse lattice, skips cells
whose corners cannot contain a body, then trilinearly interpolates only inside the remaining
cells. The noise field is global, so every chunk processes only itself (the other 288 candidates
of the vanilla neighbour loop are skipped). The lattice cache is per worldgen thread and per
chunk, keyed by the real noise parameters + seed + grid, so carvers that happen to use the same
field pay the sampling once (v0.32). Config switch: `worldgen.rock_band` — read once lazily from
`zmu-common.toml` with NightConfig (same approach as the mixin config plugin), so restart to apply.

### Broken mod resource packs

Config switch: `mixin.vanilla.discard_broken_pack` (default `true`).

- When a **mod** resource pack (pack id starts with `mod/`) has a `pack.mcmeta` section that fails
  the deserializer the caller is about to use, ZMU throws `BrokenModPackException` so NeoForge
  discards the whole pack instead of accepting a pack with invalid metadata. One concise warning
  line is logged; the full stack trace is skipped. Validation results are cached in memory for the
  session per pack id + SHA-256 of `pack.mcmeta` (never written to disk).
- Includes a fix for NeoForge 21.1.267 / FML 4.0.42: `ResourcePackLoader.packFinder` warns with
  the old translation key `fml.modloading.brokenresources`, which FML rejects with a hard crash.
  ZMU redirects it to the valid `fml.modloadingissue.brokenresources`, and also mutes the
  duplicate stack-trace log for ZMU's own `BrokenModPackException`.

### Invalid resource names: quiet logs

Config switch: `mixin.vanilla.silence_invalid_resource_name_logs` (default `false`).

Vanilla still validates names and ignores invalid entries; ZMU only removes the noise:

- the ERROR / `Util.logAndPauseIfInIde` emitted for invalid paths found by
  `PathPackResources.listPath`;
- the WARN emitted for invalid namespace directories in `PathPackResources.getNamespaces`.

### Paucal: disable the contributors check

Optional, requires **Paucal**. Config switch: `mixin.compat.paucal.paucal_contri` (default `false`).

`ContributorsManifest.fetch` returns empty maps, so Paucal's contributor lookup is skipped.

### Hex Casting: client platform and EMI id

Optional, requires **Hex Casting**; the EMI patch also requires EMI.

| Config switch | Default | Effect |
| --- | --- | --- |
| `mixin.compat.hexcasting.hexcasting_xplat` | `false` | Forces `IClientXplatAbstractions.find()` to return `ForgeClientXplatImpl`. |
| `mixin.compat.hexcasting.hexcasting_emi_plugin` | `true` | Uses the stable, non-localized id from `getSomeKindOfReasonableIDForEmi()` for the brainsweepee EMI stack instead of the localized name, avoiding a `ResourceLocation` crash in non-English languages. |

### REMI: tag stack-group exclusions

Optional, requires **REMI** (and EMI). Config switch: `mixin.compat.remi.remi_tag_exclusions`
(default `false`).

REMI's `remi:tag` and `emixx:tag` stack-group factories drop the `exclusions` field. ZMU wraps
those factories after `StackGroupManager.<clinit>` and rebuilds the parsed `EmiStackGroup` with the
parsed excluded ids, so `exclusions` works for tag stack groups too. All other parsing (tag,
registry, name, fallback) is still done by REMI itself.

## Configuration

Config files live in `config/`:

- `zmu-common.toml`
- `zmu-client.toml` (client only)

Changes take effect after a **game restart**. The Mixin config plugin reads the files directly at
load time to decide whether a Mixin should be applied; the switches only matter when the target
(vanilla code or optional mod) is present.

### `zmu-common.toml`

| Key | Default | Description |
| --- | --- | --- |
| `mixin.compat.paucal.paucal_contri` | `false` | Disable Paucal's contributors check (requires Paucal). |
| `mixin.vanilla.discard_broken_pack` | `true` | Discard broken mod resource packs; also includes the NeoForge broken-resources translation-key fix. |
| `mixin.vanilla.silence_invalid_resource_name_logs` | `false` | Silence invalid resource path / namespace log lines (entries are still ignored). |
| `mixin.vanilla.lava_sea_level` | `true` | Enable the optional `lava_sea_level` field in noise settings. |
| `mixin.vanilla.chunk_status_timing` | `false` | L2 profiler mixin (`VanillaChunkStepMixin`): time every ChunkStatus stage. Restart required. |
| `worldgen.rock_band` | `true` | Enable the `zmu:rock_band` carver type (only runs if a datapack defines and attaches one). |
| `debug.worldgen_timing` | `false` | L1 profiler: time every `zmu:rock_band` carve call per configured-carver id and shape. See below. |

### L1 worldgen timing

Set `debug.worldgen_timing = true` in `zmu-common.toml` and restart. Every `RockBandCarver.carve`
call is timed with `System.nanoTime()` and aggregated by configured-carver id (for example
`tlhworld:rock_band_ore_iron_minecraft_granite_comp`) and shape (`vein`/`blob`). This measures
active carve time only (not queue/neighbour wait).

- `/zmu profiler report` — total calls/time plus the top 30 ids (calls, total ms, avg ms, max ms)
- `/zmu profiler reset` — clear the in-memory table

Stats are in-memory only (reset on restart). The overhead when enabled is one nanoTime pair + a few
LongAdder updates per carve call; when disabled the old path is used after one boolean check.

### L2 chunk-status timing

Set both `mixin.vanilla.chunk_status_timing = true` (startup switch for `VanillaChunkStepMixin`, a mixin on
`ChunkStep.apply`) and `debug.worldgen_timing = true` (runtime switch), then restart. Each chunk stage
(biomes / noise / surface / carvers / features / initialize_light / light / spawn / full ...) is timed
until its task future completes. For async stages such as NOISE this includes executor queue wait.

`/zmu profiler report` prints, below the L1 table: completed chunk count, avg / median / p95 / p99 of the
summed stage time per chunk, and each stage's total / avg. `/zmu profiler reset` clears it too.
Stats are in-memory only; in-progress chunk records are keyed by ChunkPos until the `full` stage.

### `zmu-client.toml`

| Key | Default | Description |
| --- | --- | --- |
| `mixin.compat.hexcasting.hexcasting_xplat` | `false` | Force Hex Casting to use `ForgeClientXplatImpl`. |
| `mixin.compat.hexcasting.hexcasting_emi_plugin` | `true` | Use the stable EMI id for Hex Casting's brainsweepee stack. |
| `mixin.compat.remi.remi_tag_exclusions` | `false` | Make REMI's `remi:tag` / `emixx:tag` stack groups honor `exclusions`. |

## Project layout

```
src/main/java/com/lootdust/zmu/
├─ ZMUMod.java, ZMUModClient.java       entry points and config registration
├─ ZMUConfig.java                       COMMON / CLIENT options
├─ api/exception/BrokenModPackException.java
├─ worldgen/
│  ├─ LavaSeaLevel.java                 identity-keyed lava-level side table
│  └─ NoiseGeneratorSettingsCodec.java  vanilla noise-settings codec + optional field
└─ mixin/
   ├─ ZMUMixinConfigPlugin.java         mod-present + config gating
   ├─ vanilla/                          pack metadata, path logs, noise codec, fluid picker
   ├─ neoforge/                         ResourcePackLoader fixes
   └─ compat/                           paucal, hexcasting, remi
```

## Building

Requires JDK 21 (the project toolchain targets Java 21).

```bash
./gradlew build          # Windows: gradlew.bat build
```

The first build downloads Minecraft / NeoForge artifacts. The jar is written to
`build/libs/zmu-<version>.jar`. ModDevGradle run configurations (`runClient`, `runServer`,
`runGameTestServer`, `runData`) are available as well.

## License

GNU General Public License v3.0 (see the `license` field in `gradle.properties`).
Files originating from the NeoForge MDK template keep their own license
(`TEMPLATE_LICENSE.txt`).
