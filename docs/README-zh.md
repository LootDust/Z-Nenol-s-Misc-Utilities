# 泽内诺尔的乱乱工具箱（ZMU）

[English](../README.md) | **简体中文**

面向整合包的一个小型 NeoForge 1.21.1 工具模组：提供数据包友好的世界生成字段、模组资源包的健壮性修复，以及若干可选的其他模组兼容补丁。

所有功能都以 Mixin 实现，并由配置开关控制；兼容补丁只在目标模组存在时才会生效。

## 环境要求

| 组件 | 版本 / 说明 |
| --- | --- |
| Minecraft | 1.21.1 |
| NeoForge | 21.1.267 或更高（21.1.x） |
| Java | 21 |
| 可选兼容 | Paucal、Hex Casting、EMI（REMI 补丁需要它）、REMI |

## 功能

### 世界生成：`lava_sea_level`

原版 1.21.1 把岩浆水位写死在 `NoiseBasedChunkGenerator.createFluidPicker` 里，固定为 `-54`（岩浆的 `FluidStatus` 与 `Math.min(-54, seaLevel)` 两处都用了这个常量）。一旦数据包把 `min_y` 调低（例如降到 `-384`），`-54` 以下的空气会被全部当作岩浆，深海海底低于 `-54` 时水还会与岩浆接触，生成黑曜石平面并造成大量流体更新。

ZMU 把这个水位变成数据驱动：任意 `worldgen/noise_settings` 条目都可以在 `sea_level` 旁边加一个可选整数字段：

```json
{
  "sea_level": 63,
  "lava_sea_level": -344,
  "noise": { "min_y": -384, "height": 1280 },
  "noise_router": { },
  "surface_rule": { }
}
```

语义：

- **绝对 Y 坐标**，与 `sea_level` 同级；省略时等价于原版的 `-54`。
- 流体选择器仍按 `y < min(lava_sea_level, sea_level)` 判定，所以填得比 `sea_level` 高时会被 `sea_level` 压住。
- 只影响**噪声区块生成器的流体选择器**；`configured_carver`（`cave` / `canyon`）里的 `lava_level` 是另一套，不会改变。
- 对每个噪声设置条目生效；没写这个字段的条目行为与原版完全一致。
- 该字段经过注册表编解码器（数据包加载与客户端同步都会保留）；只有显式写了才会被编码写出。
- 缺少 ZMU 时它只是一个未知字段：原版会忽略，岩浆水位回到 `-54`。

配置开关：`mixin.vanilla.lava_sea_level`（默认 `true`），修改后需重启游戏。

实现说明：`NoiseGeneratorSettings` 是 record，所以不改动它的组件列表。`NoiseGeneratorSettingsMixin` 在 `<clinit>` 末尾把 `DIRECT_CODEC` / `CODEC` 换成能读取该可选字段的副本；解码出的值存进按实例区分的旁路表（`worldgen.LavaSeaLevel`），不参与 record 的 `equals` / `hashCode`。`NoiseBasedChunkGeneratorMixin` 用这个值重新实现了 `createFluidPicker`。

### 世界生成：`zmu:rock_band` 雕刻器

`zmu:rock_band` 是一个注册的 `WorldCarver` 类型，它不挖空气，而是"刷"出 3D 岩石体。ZMU 自己不会把任何雕刻器加到群系上，一切都由数据驱动。

1. 在 `data/<ns>/worldgen/configured_carver/<id>.json` 定义一个 configured carver，`"type": "zmu:rock_band"`，`config` 形如：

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

   - `targets`：原版 `RuleTest` + `BlockState` 列表，和矿石地物同一套 codec。`predicate_type` 可选 `tag_match`、`block_match`、`blockstate_match`、`always_true`、`random_block_match`、`random_blockstate_match`。按顺序取第一个匹配当前方块的项作为替换结果；都不匹配就不动这个方块。
   - `noise`：`NormalNoise` 参数（`firstOctave`、`amplitudes`）；`xz_scale` / `y_scale` / `seed` 调整采样。
   - `shape`：`blob`（noise > `threshold`，奶酪状块体）、`sheet`（|noise| < `threshold`，薄的 3D 条带，`threshold` 即半厚度）或 **`vein`**（|noise| < `threshold` 且 |noise2| < `threshold`：两个独立 sheet 场相交 → 加厚的 3D 曲线管网）。第二场（`noise2()`）用同一份 `noise` 参数 + 可选 `seed2`（缺省 `seed ^ 0x9E3779B97F4A7C15L`）。第一场在整张格点上采样；第二场与 mask 场是**按需（懒）采样**（v0.33）：只有第一场角点范围能跨过 (-threshold, threshold) 的格胞才取它的 8 个第二场角点，两场都过的格胞才取 mask 角点；取过的角点按区块/线程记忆，坐标与缩放公式和预采样完全一致 → 结果不变。某场角点范围不可能穿过 (-threshold, threshold) 时剪掉格胞。可选 `mask_noise`（另一组 `NoiseParameters`）、`mask_threshold`、`mask_seed` 增加稀有度遮罩：`vein` 还要求 `mask(noise) > mask_threshold`（通常用低频噪声；用角点最大值剪枝）。
   - `sample_step`（必须是 16 的约数，默认 4）、`min_y`、`max_y`：采样格点步长与竖直范围。
   - `biomes`（可选）：生物群系 HolderSet——单个 id、id 列表或 `#标签`。存在时只对所在群系在集合内的方块生效。格点始终采样真实噪声；当 `sample_step: 4` 且 `min_y` 是 4 的倍数时，用**区块内** quart 坐标按格胞粗剪枝，写入前再对每个方块做精确的区块内群系检查。数据包用它做"按群系出现"的岩带。
2. 用 `neoforge:add_carvers` 生物群系修饰器挂到群系上（字段 `biomes`、`carvers`、`step: "air"`）。
3. 如果同一个数据包可能在不装 ZMU 时加载，给 configured carver 与生物群系修饰器的 JSON 根节点都加条件：

   ```json
   "neoforge:conditions": [ { "type": "neoforge:mod_loaded", "modid": "zmu" } ]
   ```

   NeoForge 1.21.1 对数据包注册表条目（`worldgen/configured_carver`、`neoforge/biome_modifier` 等）同样应用条件；ZMU 不存在时条目会被跳过。

雕刻器运行在 CARVERS 阶段——表层规则之后、地物之前——用 `chunk.setBlockState(pos, state, false)` 写方块。它在粗格点上采样噪声，先跳过四角不可能成体的格胞，只对剩余格胞做三线性插值。噪声场是全局的，所以每个区块只处理自己（原版邻域循环里另外 288 个候选会直接跳过）。格点缓存是**按线程、按区块**的，key = 真实噪声参数 + seed + 格点布局：碰巧用同一场的多个 carver 只付一次采样（v0.32）。配置开关：`worldgen.rock_band`，改动需重启游戏。

### 损坏的模组资源包

配置开关：`mixin.vanilla.discard_broken_pack`（默认 `true`）。

- 当**模组**资源包（包 id 以 `mod/` 开头）的 `pack.mcmeta` 某一段用调用方即将使用的反序列化器解析失败时，ZMU 会抛出 `BrokenModPackException`，让 NeoForge 直接丢弃整个包，而不是接受一个元数据损坏的包。日志只保留一行简明警告，跳过完整堆栈。校验结果按“包 id + `pack.mcmeta` 的 SHA-256”在本次会话的内存里缓存，不写入磁盘。
- 同时包含一个针对 NeoForge 21.1.267 / FML 4.0.42 的修复：`ResourcePackLoader.packFinder` 用旧键名 `fml.modloading.brokenresources` 发出警告，而 FML 会直接拒绝该键并崩溃。ZMU 把它重定向到合法的 `fml.modloadingissue.brokenresources`，并屏蔽 ZMU 自己的 `BrokenModPackException` 产生的重复堆栈日志。

### 无效资源名：只静音日志

配置开关：`mixin.vanilla.silence_invalid_resource_name_logs`（默认 `false`）。

原版仍会照常校验名称并忽略非法条目，ZMU 只是去掉日志噪音：

- `PathPackResources.listPath` 遇到非法路径时输出的 ERROR / `Util.logAndPauseIfInIde`；
- `PathPackResources.getNamespaces` 遇到非法命名空间目录时输出的 WARN。

### Paucal：关闭贡献者检查

可选，需要 **Paucal**。配置开关：`mixin.compat.paucal.paucal_contri`（默认 `false`）。

让 `ContributorsManifest.fetch` 返回空表，跳过 Paucal 的贡献者查询。

### Hex Casting：客户端平台与 EMI id

可选，需要 **Hex Casting**；EMI 相关补丁还需要 EMI。

| 配置开关 | 默认 | 作用 |
| --- | --- | --- |
| `mixin.compat.hexcasting.hexcasting_xplat` | `false` | 强制 `IClientXplatAbstractions.find()` 返回 `ForgeClientXplatImpl`。 |
| `mixin.compat.hexcasting.hexcasting_emi_plugin` | `true` | 把 brainsweepee 的 EMI 堆叠改用 `getSomeKindOfReasonableIDForEmi()` 返回的稳定、非本地化 id，而不是本地化名称，避免非英语语言下的 `ResourceLocation` 崩溃。 |

### REMI：标签堆叠组的 exclusions

可选，需要 **REMI**（以及 EMI）。配置开关：`mixin.compat.remi.remi_tag_exclusions`（默认 `false`）。

REMI 的 `remi:tag` 与 `emixx:tag` 堆叠组工厂会丢掉 `exclusions` 字段。ZMU 在 `StackGroupManager.<clinit>` 之后包装这两个工厂，用解析出的排除 id 重建 `EmiStackGroup`，使标签堆叠组也能像其他组一样使用 `exclusions`。其余解析（标签、注册表、名称、回退）仍由 REMI 自己完成。

## 配置

配置文件位于 `config/`：

- `zmu-common.toml`
- `zmu-client.toml`（仅客户端）

配置修改后需要**重启游戏**。Mixin 配置插件在加载时直接读取配置文件来决定是否应用相应 Mixin；开关只在目标（原版代码或可选模组）存在时才有意义。

### `zmu-common.toml`

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `mixin.compat.paucal.paucal_contri` | `false` | 关闭 Paucal 的贡献者检查（需要 Paucal）。 |
| `mixin.vanilla.discard_broken_pack` | `true` | 丢弃损坏的模组资源包；同时包含 NeoForge 损坏资源警告键名的修复。 |
| `mixin.vanilla.silence_invalid_resource_name_logs` | `false` | 静音非法资源路径 / 命名空间日志（非法条目仍会被忽略）。 |
| `mixin.vanilla.lava_sea_level` | `true` | 启用噪声设置里的可选字段 `lava_sea_level`。 |
| `worldgen.rock_band` | `true` | 启用 `zmu:rock_band` 雕刻器类型（仅在数据包定义并挂载时才会运行）。 |

### `zmu-client.toml`

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `mixin.compat.hexcasting.hexcasting_xplat` | `false` | 强制 Hex Casting 使用 `ForgeClientXplatImpl`。 |
| `mixin.compat.hexcasting.hexcasting_emi_plugin` | `true` | Hex Casting 的 brainsweepee 堆叠使用稳定的 EMI id。 |
| `mixin.compat.remi.remi_tag_exclusions` | `false` | 让 REMI 的 `remi:tag` / `emixx:tag` 堆叠组支持 `exclusions`。 |

## 工程结构

```
src/main/java/com/lootdust/zmu/
├─ ZMUMod.java, ZMUModClient.java       入口与配置注册
├─ ZMUConfig.java                       COMMON / CLIENT 选项
├─ api/exception/BrokenModPackException.java
├─ worldgen/
│  ├─ LavaSeaLevel.java                 按实例的岩浆水位旁路表
│  └─ NoiseGeneratorSettingsCodec.java  原版噪声设置 codec + 可选字段
└─ mixin/
   ├─ ZMUMixinConfigPlugin.java         目标模组存在性 + 配置开关
   ├─ vanilla/                          资源包元数据、路径日志、噪声 codec、流体选择器
   ├─ neoforge/                         ResourcePackLoader 修复
   └─ compat/                           paucal、hexcasting、remi
```

## 构建

需要 JDK 21（工程 toolchain 为 Java 21）。

```bash
./gradlew build          # Windows 使用 gradlew.bat build
```

首次构建会下载 Minecraft / NeoForge 产物。jar 输出到 `build/libs/zmu-<版本>.jar`。ModDevGradle 提供的运行配置（`runClient`、`runServer`、`runGameTestServer`、`runData`）同样可用。

## 许可

GNU General Public License v3.0（见 `gradle.properties` 的 `license` 字段）。
来自 NeoForge MDK 模板的文件保留其自身许可（`TEMPLATE_LICENSE.txt`）。
