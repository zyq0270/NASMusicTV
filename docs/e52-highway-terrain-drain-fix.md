# E52「旷野公路」地形缺失、山体盖路与冷启动误降档修复技术方案

> **状态**：v2.40.6 同版本内修复（不升号），私有分支 `feat/e51-private` `168f1a0` / main `74f58c9` 已本地提交；真机（小米 22081212C）已验收；本机私有包含 E51/E52 上游衍生源码，**不可公开发布**。
> **适用分支**：E52 源码仅在 `feat/e51-private`；main 通过 gitignored 覆盖层 `app/src/e51-overlay/ovl/...` 承载同一份源码，`sync_private_overlay.py --check` 0 漂移。
> **关联文档**：`docs/e52-highway-performance-plan.md`（v2.40.6 性能方案总览）、`docs/technical-overview.md`、本轮工作日志 `.workbuddy/memory/2026-12-25.md`。

---

## 一、问题与目标

真机反馈（2026-12-25）：

| # | 现象 | 用户原话 |
|---|---|---|
| P1 | 高刷手机显示 120 fps 仍触发自适应降档 | 「手机上帧率并不低，现在是120，为何还要降级？」 |
| P2 | 地形几乎全部缺失 | 「基本上所有的地形都没加载出来」 |
| P3 | 山体破面从上方盖住道路 | 「还有山体破面覆盖道路的问题」 |

要求：自行用 USB 连接手机取证；允许编译 `debug + release key` 覆盖安装，不清除本地存储数据；随后用 debug 包模拟低性能电视钉档验证画面。

**目标**：在不升版本号的前提下，定位真实根因，修复三层地形加载与自适应误判，保证高/低自适应档位下道路与地形连续、不出现天空穿地或山体盖路。

---

## 二、相关架构（修复前基线）

### 2.1 三层地形与道路切槽

| 层 | 格边长 | 分辨率 | 道路切槽 | 职责 |
|---|---|---|---|---|
| `near` | `cellSize = 10` | 20（LOW 12） | ✅ 0.5 m 级 | 相机周围 ±5 格方形窗（121 格） |
| `corridor` | `cellSize = 10` | 10（LOW 6） | ✅ 1 m 级 | 沿路 5 格宽 × 75 行前瞻条带（≤480 槽） |
| `far` | `farSize = 700` | `farRes = 70`（10 m 子格） | ❌ 无切槽 | 3×3 远景窗；通过 `HighwayFarHole` 在索引层裁掉「近景窗 ∪ 走廊」对应的 10 m 子格 |

绘制顺序为「远 → 走廊 → 近」，近/走廊用 `glPolygonOffset(-1f, -2f)` 前移；远景洞必须与走廊**同宽**（`HighwayFarHole.HALF_WIDTH = HighwayCorridor.HALF_WIDTH = 2`），否则无切槽的远景会从上方盖住带切槽的走廊/路面。

### 2.2 槽位 VBO + 后台并行建格（D1）

- `near` / `corridor` / `far` 各一个固定槽位 VBO，用 `glBufferSubData` 增量上传；`nearSlotKeys` / `corridorSlotKeys` / `farSlotKeys` 记录每槽当前对应的格键，空槽写退化几何。
- `HighwayCellBuildWorkers` 用 2 个后台线程，每线程一套独立 `HighwayTerrainMeshBuilder` + heightmap/treemap，消费 `PriorityBlockingQueue<Job>`：
  - 组优先级：`GROUP_FAR_WINDOW=0` → `GROUP_NEAR=1` → `GROUP_CORRIDOR=2` → `GROUP_NEAR_PREFETCH=3` → `GROUP_FAR_PREFETCH=4`，组内按 `submit` 时刻 FIFO。
  - `inflight: ConcurrentHashMap<Long, Boolean>` 按 `(cx, cz, lod)` 去重；worker 建完**先摘 `inflight` 键、再入 `done` 队列**。
  - `done: PriorityBlockingQueue<Done>` 按 `submittedNs` 升序（FIFO）出队，`offerDone` 溢出时优先保 FAR 件。
- `HighwayGlScene.drainWorkerResults()` 每帧最多收 `cellWorkerCount * 4 = 8` 件，按 `Done.lod` 分拣：

```kotlin
val d = w.poll() ?: break
val key = cellKey(d.geometry.cellX, d.geometry.cellZ)   // ⛔ 依赖几何自带坐标
when (d.lod) {
    Lod.FAR      -> { farCellCache[key] = d.geometry; farInflightKeys.remove(key); drainFarArrived = true }
    Lod.CORRIDOR -> { corridorCellCache[key] = d.geometry; drainCorridorArrived = true }
    Lod.NEAR     -> { nearCellCache[key] = d.geometry; drainNearArrived = true }
}
```

### 2.3 自适应画质（E0）

`HighwayAdaptiveQuality` 按干净帧窗口平均帧时决策：
- `DOWN_MS = 22.0`、`COMFORTABLE_MS = 17.5`、`UP_HOLD_MS = 8000.0`、`WARM_UP_FRAMES = 8`、`MIN_WINDOW_FRAMES = 4`、`MAX_WINDOW_FRAMES = 50`、`WINDOW_MS = 1500.0`。
- 平均 `> 22 ms` 即降档并把该档写入 `forbidden`（**本会话不再进入**）；TV 阶梯 `0.35 / 0.30 / 0.25 + featureMask 15/3/1/0`，`nasmusic_e52_cond=2` 时追加 `0.22 / 0.20 / 0.18`。
- `HighwayGlScene.onDrawFrame()` 只在 `pinnedAdaptiveLevel < 0 && bootStage == BOOT_DONE && lastVegMs < VEG_CLEAN_MS` 时喂帧（不用 `meshMs` 闸，避免稳态槽位维护把自适应锁死）。

---

## 三、真机诊断与证据链

### 3.1 取证条件

- 设备：小米 22081212C（adb `91846823`，Adreno 730 / Android 13），`nasmusic_fps=1`（仅开右上角 fps 显示）。
- 包：`./gradlew :app:assembleDebug -Pdebug.releaseSigning=true -Plofi.city=true`，`adb install -r`（release 签名，保留本地数据）。
- 关键日志：`adb logcat -d -s Highway:I`，关注 `scene stats`、`frame stats`、`hitch`、`E52 adaptive`、`workerdiag#`。
- 在 `HighwayCellBuildWorkers` 注入 `builtCount / lastBuildMs / activeJob / pollCount`，在 `HighwayGlScene` 注入 `drainCalls / drained=N/C/F` 与缓存、槽位实数统计。

### 3.2 初始现象

- 120.9 fps 时 `corridorSlots` 从 36 掉到 17/13/0，`vegGrass` 从 1568 掉到 0，`terrainCells≈122`、`corridorRows=0` —— 高帧率恰恰是「几乎没画地形」的空负载。
- 诊断包冷启动后出现连续降档：`level 0 -> 1 (meanMs=24.1/48.9)` → `2 (28.6)` → `3 (23.3)` → `4 (23.2)`。

### 3.3 决定性的分拣证据

```text
workerdiag#2400 inflight=1132 pend=1130 g=6/132/500/489/3 lod=621/500/9
  done=0(N0/C0/F0) alive=true built=638 lastMs=46 polls=640 active=FAR(0,1)
  cache=N0/C0/F1 slotReal=N0/C0/F1 vegPacked=0
  drainCalls=2401 drained=N1/C0/F637
```

解读：worker 建成 638 件中 **637 件是 FAR、0 件 CORRIDOR、仅 1 件 NEAR**；但 `farCellCache` 始终只有 1 格、远景槽实数始终 1。说明远景完成件全部被写到了**同一个错误键**上，当前 3×3 远景窗其余 8 格永远拿不到几何，于是每帧以最高组 0 重提 FAR 任务，组 1/2 的 NEAR/CORRIDOR 无限饥饿。

---

## 四、根因

### 4.1 主根因：远景格几何漏传坐标 → 完成件分拣错键

`HighwayTerrainMeshBuilder.buildFarCell(cellX, cellZ)` 在返回 `HighwayCellGeometry(...)` 时**没有传 `cellX / cellZ / res`**，三者取类默认值 `0 / 0 / 0`（`buildNearCell` 则正确传入了）。

后果链：

1. worker 按真实 `(cx, cz, lod=FAR)` 建完远景格，`Done.geometry.cellX/cellZ` 恒为 `0/0`；
2. `drainWorkerResults()` 用 `cellKey(geometry.cellX, geometry.cellZ)` 分拣 ⇒ 全部 `farCellCache[key(0,0)] = g` 相互覆盖；
3. `maybeRebuildMesh()` 的 3×3 远景窗按 `cellKey(farX+dx, farZ+dz)` 查缓存 ⇒ 8/9 永远 miss，每帧 `submitCellJob(..., Lod.FAR)` 落到 `GROUP_FAR_WINDOW=0`；
4. `farCellCache.keys.retainAll(want)` 又清掉非当前窗的键，宽度恒为 1；
5. 组 0 任务不断被重提，worker 被 FAR 重建占满 ⇒ 组 1 近景、组 2 走廊长期饥饿 ⇒ 近景窗空 + 远景洞仍按窗/走廊裁切 = **大面积天空穿地**；走廊缺格而远景无切槽面仍在 = **山体破面盖住道路**；
6. 重提风暴 + 单格 46–176 ms 构建 + 频繁 GC 造成持续慢帧 ⇒ 自适应降档。

### 4.2 次根因：冷启动加载尖峰触发自适应误降档

修复 4.1 后地形全部加载正常，但冷启动 14 s 仍出现一次 `level 0 -> 1 down (meanMs=23.1)`。对应 hitch：

```text
hitch frameMs=148.6 count=121 phasesMs=11.2/129.2/0.2/6.2/0.1/0.6
  gcCount=13(+1) gcTimeMs=9872(+2414) cells=121+9 grass=9523 heapMB=338.2/512
```

首轮地形/植被填充、纹理上传与 GC 尖峰把 1.5 s 窗口均值抬到 23.1 ms > 22 ms，于是把最高档写入 `forbidden`。而降档后稳态仅 `meanMs=10.3`，说明该次降档与设备真实渲染能力无关。

---

## 五、修复方案

### 5.1 远景格几何写回格坐标与分辨率

文件：`app/src/main/java/com/nasmusic/tv/visualizer/highway/terrain/HighwayTerrainMesh.kt`（`buildFarCell`）

```kotlin
return HighwayCellGeometry(
    vertexCount = vc,
    positions = positions,
    normals = normals,
    heightOffsets = heightOffsets,
    roadProximity = roadProximity,
    treeMask = treeMask,
    curvature = curvature,
    indices = gridIndices(res),
    cellX = cellX,
    cellZ = cellZ,
    res = res
)
```

与 `buildNearCell` 口径一致；纯元数据写回，不改变任何顶点/索引数值，不影响既有逐 float parity 门禁。

### 5.2 冷启动加载期自适应宽限

文件：`app/src/main/java/com/nasmusic/tv/visualizer/highway/HighwayGlScene.kt`

- 新增 `adaptiveBootGraceUntilNs` / `adaptiveBootGraceApplied`，常量 `ADAPTIVE_BOOT_GRACE_MS = 25_000L`。
- 仅在 `BOOT_WORLD -> BOOT_DONE` 的真实冷启动处设置宽限截止时刻（Surface 重建复用世界时不重复触发）。
- 宽限期内不喂 `adaptive.onFrame(frameMs)`；到期后调用 `adaptive.restartWindow(HighwayAdaptiveQuality.WARM_UP_FRAMES)` 清空加载期统计再重新计量。

```kotlin
if (pinnedAdaptiveLevel < 0 && bootStage == BOOT_DONE &&
    (adaptiveBootGraceUntilNs == 0L || now >= adaptiveBootGraceUntilNs)
) {
    if (!adaptiveBootGraceApplied && adaptiveBootGraceUntilNs != 0L) {
        adaptiveBootGraceApplied = true
        adaptive.restartWindow(HighwayAdaptiveQuality.WARM_UP_FRAMES)
    }
    if (lastVegMs < VEG_CLEAN_MS.toLong()) {
        adaptive.onFrame(frameMs)?.let { applyAdaptiveDecision(it) }
    }
}
```

**为什么不改 `HighwayAdaptiveQuality` 本体**：既有 6 档/9 档决策与栅栏逻辑均通过门禁用例，冷启动误判是「喂入的帧不属于稳态」这一调用侧问题，宽限 + 重开窗口即可根治，不动降档阈值与 `forbidden` 语义；真慢设备宽限结束后仍在下一窗降档。

### 5.3 回归门禁

| 文件 | 新增/修订 |
|---|---|
| `HighwayCellWorkerParityGateTest.kt` | 新增 `farCellGeometryCarriesCellKeyForWorkerDrain`：对 3 组格坐标 × GL/worker 两条路径断言 `cellX / cellZ / res` 与提交坐标一致 |
| `HighwayPerfBudgetGateTest.kt` | `cleanFrameGateOk` 放宽 boot→veg 正则跨度并钉住 `adaptiveBootGraceUntilNs` / `ADAPTIVE_BOOT_GRACE_MS` / `adaptive.restartWindow(`；仍禁止 `meshMs`/`MESH_CLEAN_MS` 绝对耗时闸 |

诊断期临时插桩已全部回退，仅保留生产修复两处。

---

## 六、验证结果

### 6.1 门禁

| 门禁类 | 结果 |
|---|---|
| `HighwayPerfBudgetGateTest` | 通过 |
| `HighwayAdaptiveQualityGateTest` | 通过 |
| `HighwayCellWorkerParityGateTest` | 通过（14 例含新增用例） |

合计 **38 例 0 失败**；主代码与全量测试源码编译通过。

### 6.2 真机默认自适应

- `scene stats`：`terrainCells=130`、`corridorSlots≈350`、`farIndexCount=261780`、`nearIndexCount=290400`、草 ~10000、树/灌木正常；
- `E52 adaptive: level 0 steady (meanMs=16.4)`，宽限内无降档，稳态 59.6 fps；
- 截图：`logs_temp/hw_adapt_final.png`（地形连续、道路无山体覆盖、无天空穿地）。

### 6.3 模拟低性能电视钉档（`debug + release key`）

| 开关组合 | 自适应档位 | 画面 | 帧率 |
|---|---|---|---|
| 自适应（无开关） | level 0（0.35 / feat=15） | 正常 | 59.6 fps |
| `nasmusic_e52_level 5` + `nasmusic_tier low` | 0.25 / feat=0（关墙/反光片/桥影/牌面） | 正常，地形与道路连续 | 50.3 fps |
| `nasmusic_e52_cond 2` + `nasmusic_e52_level 8` | 0.18 / feat=0 | 正常，地形与道路连续 | 62.5 fps |
| `level 8` + `nasmusic_tier low`（陡坡段） | 0.18 / feat=0 + LOW 几何 | 路面无覆盖、无空洞；陡坡远景洞边界有低分辨率方块接缝 | — |

第四行的方块接缝来自 `LOW_NEAR_RES=12 / LOW_MED_RES=6` 与 10 m 远景洞网格的固有采样精度差（属 LOW 画质档既有取舍，见 `HighwayQualityTier.kt` 对 LOW 档参考帧未归档的说明），**非降档或本轮修复引入**。诊断开关已全部从 `Settings.Global` 删除。

---

## 七、版本、提交与边界

- **版本口径**：修复已有功能的问题不升号；`versionCode=246 / versionName=2.40.6` 不变，`CHANGELOG.md` 在 v2.40.6 的 `Fixed` 段追加一行结果描述（不写实现细节）。
- **提交**：私有 `feat/e51-private` `168f1a0`；main `74f58c9`。两分支 docs 白名单外 0 差异；覆盖层 `sync_private_overlay.py --check` 0 漂移。均未 push / tag / Release。
- **构建与分发边界**：本地 release 包按 `-Plofi.city=true` + 私有覆盖层构建，含不可再分发上游衍生源码，**仅本机使用，不可公开发布**；私有分支永不 push / tag / Release。
- **遗留项**：
  1. `nasmusic_tier low` 陡坡段远景洞边界低分辨率方块接缝（如需根治须单独调整 LOW 档 `res` 或远景洞对齐策略）。
  2. 电视目标机（创维 9R54_G8S，API 22）本轮未实测； Owner 不授权代理自主操作电视，需所有者本人安装验证。
