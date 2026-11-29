# 式卡格式（草案）

式卡是规划 39 八步里的第 ① 步：设计一卷功法时只填这一份。F3 的骨架生成器读它，再读[式型表](form_types.toml)和回归出的[式型默认值](form_type_defaults.toml)，生成目录条目、语言键占位、测试骨架和动作规格草稿。这一页是草案，字段等 F3 做生成器时再定稿。

## 放在哪

每卷一份，放在内容附属仓 `docs/cards/<卷 ID 路径>.card.toml`，例如云溪上卷是 `docs/cards/yunxi_upper.card.toml`。放 `docs/` 而不放资源目录：式卡是设计输入，不进 JAR；改式卡也不改变构建产物的内容键。

## 字段

### 卷头

| 字段 | 含义 |
|---|---|
| `schema` | 式卡格式版本，现为 1 |
| `book`、`volume` | 书和卷的 ID |
| `family` | 兵器族，取规划 39 §3.1 族表：单手快兵、重兵、拳掌、腿、守、弓弩 |
| `tier` | 节奏档：快兵或重兵。定占用，不定输出 |
| `realm` | 凡人、游炁、真炁。凡人卷只收肌肉做功，无真元、无状态；游炁卷每式一个功能；真炁卷才有复合功能 |

### 每式一节 `[[forms]]`

| 字段 | 含义 | 缺省 |
|---|---|---|
| `id` | 式 ID | 必填 |
| `type` | 式型 ID，见式型表 | 必填 |
| `role` | 定位：入门、常规、功能、群体、长控制（规划 39 §2.2） | 常规 |
| `hits` | 拍数；多拍式的末拍占四成以上 | 1 |
| `targets` | 目标上限 | 1 |
| `cost` | `"肌肉"` 只收做功；`"真元"` 按元价中心折真元 | 凡人卷为肌肉，其余为真元 |
| `deviation` | 和式型中心的偏离，见下 | 空，照式型中心 |
| `ai` | 和式型默认 `ai_hints` 的差，字段路径同生成文件 | 空，照默认 |
| `motion` | 和动作族默认的差：幅度（远、中、近）、弧（大、小）、落点（高、中、低）、力度（轻、重） | 空 |
| `follow_up` | 承接：前式 ID、起播毫秒 | 空 |

### 偏离 `deviation`

每条写「哪个量偏多少个 σ、为什么、拿什么换」：

```toml
deviation = [
  { quantity = "M", sigma = -3.0, reason = "入门式：倍率压到最低一档" , pays = "冷却 -2.5σ、周期 -2.7σ" },
]
```

- `quantity` 取生成器用得上的量：`M`（总倍率）、`B`（占用）、`起手`、`冷却`、`距离`、`元价`。`C`、`T`、`B/C` 由这几项算出，不单独写。
- 生成器把 `中心 × exp(sigma × σ)` 换成数。中心和 σ 都取式型默认值文件里本档的那一行，σ 是全目录合并估的那一个。
- 时刻按 50 ms 取整，倍率按 0.05 取整。收势 = 占用 − 起手 − 持段，持段按拍数和族默认的拍距算。
- 超出 ±2σ 的偏离必须写 `pays`，参考报告会核对换的那一项是否真的同向偏了（F0 的补偿核对）。对不上的只列出来，不拦合并。

## 样例：云溪剑法·上卷

下面这份按主线目录反写，用来核对格式：照它生成，数值应当和现在的目录一致。

```toml
schema = 1
book = "meridian_story:yunxi"
volume = "meridian_story:yunxi_upper"
family = "单手快兵"
tier = "快兵"
realm = "凡人"

[[forms]]
id = "meridian_story:wind_thrust"
type = "thrust"
role = "入门"
deviation = [
  { quantity = "M", sigma = -3.0, reason = "入门式：倍率压到最低一档", pays = "起手、占用、冷却都短" },
  { quantity = "起手", sigma = -1.6, reason = "快出手，开局先手" },
  { quantity = "B", sigma = -1.8, reason = "收势短，接普通攻击" },
  { quantity = "冷却", sigma = -2.5, reason = "两秒一放，空档里反复用" },
  { quantity = "距离", sigma = 1.2, reason = "直刺够得远，2.9 格" },
]
ai = { "maximum_distance" = 2.9 }
motion = { amplitude = "远", arc = "小", height = "中", force = "轻" }

[[forms]]
id = "meridian_story:moon_lift"
type = "rising_cut"
role = "群体"
targets = 2
deviation = [
  { quantity = "M", sigma = -0.6, reason = "扫两人，单人倍率略低" },
  { quantity = "B", sigma = -1.1, reason = "凡人卷收短" },
  { quantity = "冷却", sigma = -0.9, reason = "同上" },
]
ai = { "maximum_distance" = 1.8, "combat.surrounded_weight" = 4 }
motion = { amplitude = "近", arc = "大", height = "低", force = "轻" }

[[forms]]
id = "meridian_story:flash_parry"
type = "quick_parry"
role = "功能"
```

核对（中心取 11-29 按平衡树回归的值）：

| 式 | 量 | 式型中心 | 偏离 | 生成值 | 目录现值 |
|---|---|---|---|---|---|
| 追风直刺 | M | 1.475 | −3.0σ（σ=0.184） | 0.85 | 0.85 |
| | 起手 | 0.375 s | −1.6σ（σ=0.255） | 0.25 s | 0.25 s |
| | 冷却 | 3.0 s | −2.5σ（σ=0.165） | 2.0 s | 2.0 s |
| 月弧轻撩 | M | 0.775 | −0.6σ | 0.70 | 0.70 |
| | 冷却 | 3.5 s | −0.9σ | 3.0 s | 3.0 s |
| 瞬息格剑 | 全部 | 本式型只有这一式 | 无 | 同目录 | — |

上卷三式都是凡人式，`cost = "肌肉"` 是缺省，不用写。追风直刺、月弧轻撩现在缺 `ai_hints`，样例的 `ai` 一栏就是补上去的值；F2 的结构检查会要求补。

## 生成器要校验的

- `type` 在式型表里；`family` 在式型的 `families` 里，否则这一式要走新族（新族归 Astra 或 Opus）。
- 每式的效果都能从 `technique.proto` 的现有 `TechniqueEffect` 里选出来；做不到的整卷单独写规划，不进流水线。
- `deviation` 的量名、`ai` 的字段路径都认得；超出 ±2σ 的写了 `pays`。
- 凡人卷没有真元费和状态。
