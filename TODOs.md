# ZMU 世界生成耗时统计工具 · TODO

> 状态：**L1 已实现**（debug.worldgen_timing + /zmu profiler report|reset）；**L2 已实现**（mixin.vanilla.chunk_status_timing 开 VanillaChunkStepMixin + debug.worldgen_timing 运行时开）；L3 短期不做。
>
> 用户先让位给**性能优化**（不是先完善 profiler）：v0.32 字段缓存 + biome early-out，v0.33 vein 第二场/mask 懒采样已上。已知待改的计量问题（之后再做）：L2 的 chunk key 只有 `ChunkPos.toLong`、没有维度；L2 是 apply→future 完成的 latency（含排队，不等于 CPU）；只累加各 stage 时长，未计 stage 间 gap 与 EMPTY；report 未区分 generation / loading pass-through。

## 目标

给 `zmu:rock_band` / zmu 世界生成一个可开关的调试统计工具，能回答：

- 每个区块柱（16×16×height）生成花了多久，某个阶段花了多久；
- 平均区块生成耗时、分位数（median / p95 / p99）与最近若干区块的明细；
- zmu 各 `rock_band` carver（按 configured carver id / 形状 vein·blob / 变体）每区块各花多少时间。

## 范围

### L1 — zmu carver 耗时（先做，零 Mixin）

- 在 `RockBandCarver.carve` 入口/出口 `System.nanoTime()`，出口累计。
- 归因维度：configured carver id（由 `RockBandConfiguration` 对象到 registry id 的 identity 映射；取不到记 `unknown`）、`shape`（vein / blob）、命中块数 / 进入内循环的格胞数（可选）。
- 指标：调用次数、total / avg / max ns，按 chunk 与全局聚合都要。
- 直接得到「23 个 vein carver 里谁最贵、每 chunk 各多少」。

### L2 — 每个区块的生成阶段耗时（需要 Mixin）

- 在 `ChunkStatus`（EMPTY → STRUCTURE_STARTS → … → BIOMES → NOISE → SURFACE →
  CARVERS → FEATURES → … → FULL）每个 step 的 task 外层打点。
- 以 `ChunkPos`（`long`）为 key，跨多个 worker task/tick 累加该 chunk 各 stage 的
  **active time**，在 FULL 时结算成一条记录；未完成/取消的 chunk 要清理。
- 区分 **active time**（任务体内执行）和 **latency**（提交到完成，含排队/等邻块）；
  后者不能直接当生成耗时。
- 输出：每区块柱总耗时（最近 N 条 / 指定坐标查询）、平均、median、p95、p99；
  各 stage 的累计与占比。
- 过滤（可选的后置分析即可）：dimension、区块坐标范围、biome（id/tag，BIOMES 之后才知，
  可报告时过滤）。开关/查询走命令（见下）。

## 输出 / 命令（计划）

- `/zmu profiler start [label]` / `stop` / `reset` / `report`
- `/zmu profiler recent [N]`、`/zmu profiler chunk <x> <z>`
- `report` 输出聚合（总样本数、mean/median/p95/p99、按 stage、按 zmu carver id）。
- 可选导出：`config/zmu/profile-*.json`（或 CSV）。
- MVP 先做内存态；导出/持久化可后补。

## 实现注意

- **多线程**：区块生成在 worker 线程池上跑。用 `ThreadLocal` 栈 + `LongAdder` /
  每线程小数组，最后归并；热路径不加锁。开关用 `volatile boolean`，关闭时只剩一次分支。
- **开销**：`System.nanoTime()` 每调用几十 ns。按 stage / carver 打点（每 chunk
  最多几百次）可接受；**不要逐方块打点**。必要时按 1/N chunk 采样。
- **不要动用 `RandomSource`**：统计不能消耗随机数，否则会改变世界生成。
- **存储**：逐 chunk 全存会膨胀 → 环形缓冲（最近 ~1024 条）+ 聚合直方图。
- **测量偏差**：JIT 预热前头几十个 chunk 偏慢，要丢弃或分段报告。
- **归因**：L1 只需要 zmu 自己的 carver；不引入对数据包内容的假设。

## 分步计划

1. Profiler 核心：开关、线程安全累加器、环形缓冲、报告数据结构。
2. L1：`RockBandCarver.carve` 打点 + 按 id/shape 聚合；`/zmu profiler` 基础命令。
3. L2：Mixin `ChunkStatus`/task 边界，按 `ChunkPos` 累加；阶段报告 + 分位数；
   处理取消清理、跨 task 聚合。
4. 可选：导出文件、简单过滤（dimension / region / biome）。

## 明确不做（短期）

- **L3**：通用地给其他 mod 的 carver / feature 按 id 归因、数据包定义的复杂条件规则、
  按地物/结构的逐项统计。工作量大且与 Minecraft 内部版本耦合更强，短期不考虑。
- 不做逐方块/逐采样点的细粒度计时（开销大、意义有限）。
