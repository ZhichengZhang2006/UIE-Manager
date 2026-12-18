# -*- coding: utf-8 -*-
"""生成示例实验数据（JSON），供 Java 版首次启动时灌入数据库。"""
import json, os

def fm(**kw):
    lines = ["---"]
    for k, v in kw.items():
        if k == "src":
            k = "from"
        if isinstance(v, list):
            lines.append(f"{k}: [{', '.join(v)}]")
        elif isinstance(v, dict):
            lines.append(f"{k}:")
            for kk, vv in v.items():
                lines.append(f'  "{kk}": {vv}')
        else:
            lines.append(f"{k}: {v}")
    lines.append("---")
    return "\n".join(lines)

projects = []

# ============ 课题 1 ============
p1 = {
  "slug": "coral-net",
  "content": fm(
      title="Coral-Net 珊瑚礁影像增强（示例）",
      order=1,
      status="active",
      summary="面向浅海珊瑚礁拍摄的退化影像增强示例课题，用来演示课题→版本→分支的三级结构。",
      tags=["示例", "色彩校正", "浅海"],
      date="2026-11-02",
  ) + """

# Coral-Net 珊瑚礁影像增强（示例）

> 这是一份**演示数据**，随项目初始化自动写入，用来展示实验管理器怎么组织一次完整的研究过程。
> 里面的数值是为了让界面有内容可看而编的，**不是真实实验结果**。

## 要解决的问题

浅海珊瑚礁影像常见三种退化同时出现：

1. 水体吸收导致红色通道衰减，画面整体偏青
2. 悬浮颗粒造成前向散射，对比度下降
3. 水面波动引入不均匀照明

单独处理其中任何一种都不够——只做色彩校正会把颗粒噪声一起放大，
只做去雾又会把珊瑚的红褐色饱和度一起压掉。

## 为什么这样组织版本

- **v1.x** 先解决"看起来对不对"：颜色与对比度，用有参考指标衡量。
- **v2.x** 再解决"下游能不能用"：把增强结果送进检测器看有没有真的帮上忙。

这两件事的评价标准完全不同，所以拆成两个大版本，而不是塞进同一批分支里。

## 阅读顺序建议

先看 v1.0 的 `color-restore` 分支拿到基线数字，再看 `scatter-aware` 理解为什么单一色彩校正在浑浊水体上会失效，
最后看 v2.0 确认这些提升在下游任务上是否还成立。
""",
  "versions": []
}

p1["versions"].append({
  "slug": "v1.0-color",
  "content": fm(
      title="1.0 · 色彩与对比度复原",
      order=1,
      status="done",
      summary="先把画面调到「看着对」，用有参考指标把基线钉住，再谈无参考场景。",
      tags=["色彩校正", "基线"],
      date="2026-11-05",
  ) + """

# 1.0 · 色彩与对比度复原

## 版本目标

在**有参考**的数据上先把基线做扎实。没有这一版打底，后面所有无参考的改进都说不清是自己有效还是基线太弱。

## 相对上一版的改动

这是第一个版本，从零开始。

## 并行分支说明

```
color-restore     ← 直接做通道补偿，最简单，先把数字钉下来
scatter-aware     ← 把散射也建模进去，更复杂但更能解释浑浊场景
```

两条分支处理的是同一批数据的同一批指标，因此可以直接横向比较。

## 本版结论

`scatter-aware` 在高浑浊子集上明显更好，但在清水子集上反而略差——
说明"要不要一次把散射解掉"取决于水体类型，不是单选。
这个结论直接引出了 v2.0 里"按浑浊程度分档"的想法。
"""
, "branches": []})

p1["versions"][0]["branches"].append({
  "slug": "color-restore",
  "content": fm(
      title="A · 通道补偿基线",
      order=1,
      status="done",
      src="原始数据",
      dataset="CoralDemo-S",
      summary="用简单的红通道增益补偿把偏青拉回来，作为后续所有改进的对照基线。",
      metrics={"PSNR": "24.31", "SSIM": "0.812", "UIQM": "2.71"},
      tags=["基线", "色彩"],
      date="2026-11-06",
  ) + """

# A · 通道补偿基线

## 1. 思路

水体对红光的吸收远强于蓝绿光，所以退化影像的红色通道整体偏低。
最直接的补偿办法是**按通道分别做灰度世界假设**，再对红通道额外给一个增益。

$$\hat{I}_R = \min\left(1,\; \alpha \cdot I_R\right),\qquad \alpha = \frac{\bar{G}+\bar{B}}{2\bar{R}}$$

`α` 用一个安全上限截断，避免极暗的红色通道被放大成噪点。

## 2. 实现要点

- 增益在**线性光**空间算，不在 sRGB 空间算，否则补偿量偏小
- 分块估计 `α` 再上采样，避免全局增益在画面明暗交界处产生色带
- 补偿后整体做一次直方图拉伸，把动态范围拉回可用区间

## 3. 结果

| 数据集 | PSNR | SSIM | UIQM |
|---|---:|---:|---:|
| CoralDemo-S（清水） | 25.84 | 0.847 | 2.83 |
| CoralDemo-T（浑浊） | 22.78 | 0.777 | 2.59 |
| 平均 | 24.31 | 0.812 | 2.71 |

## 4. 这条分支的意义

数字不算亮眼，但它把"什么都不做"和"做了一点点"之间的差距量化了。
后面每条分支都拿它当分母，超过它多少才是真本事。

## 5. 已知问题

浑浊子集上提升很小。原因很直接：通道补偿只处理**颜色偏移**，
对散射造成的**对比度损失**无能为力。
"""
})

p1["versions"][0]["branches"].append({
  "slug": "scatter-aware",
  "content": fm(
      title="B · 散射感知联合复原",
      order=2,
      status="done",
      src="A · 通道补偿基线",
      dataset="CoralDemo-S",
      summary="把水下成像模型显式拆成衰减项与散射项，分别估计后联合复原。",
      metrics={"PSNR": "29.06", "SSIM": "0.883", "UIQM": "3.24"},
      tags=["散射", "物理模型"],
      date="2026-11-09",
  ) + """

# B · 散射感知联合复原

## 1. 创新点

从 A 的失败里得到的教训：**颜色偏移和对比度损失是两个物理过程，不该用一个增益一起糊过去**。

用水下成像模型把两者拆开：

$$I(x) = J(x)\,t(x) + A\,(1 - t(x))$$

- `J` 是待恢复的清晰影像
- `t` 是透射率，随距离指数衰减
- `A` 是背景光

关键在于：**`t` 对三个通道是不同的**，红光的衰减系数最大。A 分支把三个通道当同一个增益处理，
本质上是假设了 `t_R = t_G = t_B`，这个假设在浑浊水体里误差非常大。

## 2. 实现方式

1. 先用暗通道先验粗估 `t`，再按通道分别精修得到 `t_R, t_G, t_B`
2. 背景光 `A` 取最亮 0.1% 像素的均值，并做去白点保护
3. 反解 `J` 时对分母做下限保护，抑制噪声放大
4. 最后接一个轻量色彩校正网络修正残余偏色

### 2.1 伪代码

```text
t = dark_channel_prior(I)
t_R, t_G, t_B = refine_per_channel(t)
A = mean(brightest_0.1pct(I))
J = (I - A) / max(t, 0.1) + A
J = color_correction_net(J)
```

## 3. 结果

| 子集 | PSNR | SSIM | UIQM |
|---|---:|---:|---:|
| 清水 | 25.12 | 0.836 | 2.79 |
| 浑浊 | 32.99 | 0.929 | 3.69 |
| 平均 | **29.06** | **0.883** | **3.24** |

## 4. 一个反直觉的现象

清水子集上**比 A 还差**（25.12 vs 25.84）。

原因不是实现错了，而是清水的 `t` 本来就接近 1，散射项几乎为零。
这时候强行估计并反解 `t`，估出来的误差反而成了噪声。

> 结论：散射建模要**按浑浊程度决定用不用**，不能一刀切。
> 这条观察直接促成了 v2.0 的分档思路。

## 5. 与 A 的关系

B 不是 A 的替代品，是 A 在浑浊场景下的补丁。
真实系统里应该是一个**路由器**：先判断浑浊度，再选走 A 还是走 B。
"""
})

p1["versions"].append({
  "slug": "v2.0-downstream",
  "content": fm(
      title="2.0 · 面向下游任务的分档增强",
      order=2,
      status="active",
      summary="按浑浊度分档选择增强策略，并用检测器验证提升是否真的传导到下游。",
      tags=["下游任务", "分档"],
      date="2026-11-18",
  ) + """

# 2.0 · 面向下游任务的分档增强

## 版本目标

v1.0 证明了"增强得好看"和"增强得有用"是两件事。
这一版把评价终点从像素指标挪到**检测器性能**，并引入浑浊度路由。

## 相对上一版的改动

- 不再追求单一模型打天下，改为**按浑浊度分档**调用不同策略
- 评价主指标从 PSNR/SSIM 换成下游 mAP，像素指标降为参考

## 并行分支说明

```
turbidity-router  ← 先解决"怎么判断该走哪条路"
joint-finettune   ← 再试"能不能干脆端到端一起训"
```

两条分支互相独立，可以并行跑，最后在版本说明里汇总取舍。

## 待确认问题

- 浑浊度路由的判断阈值目前是人工定的，没有数据支撑
- 端到端方案在小数据集上的稳定性还没验证
"""
, "branches": []})

p1["versions"][1]["branches"].append({
  "slug": "turbidity-router",
  "content": fm(
      title="C · 浑浊度分档路由",
      order=1,
      status="active",
      src="B · 散射感知联合复原",
      dataset="CoralDemo-S",
      summary="用一张轻量分类器判断输入属于清水还是浑浊，再决定走 A 还是走 B 的增强路径。",
      metrics={"路由准确率": "0.931", "下游mAP": "0.447"},
      tags=["路由", "效率"],
      date="2026-11-20",
  ) + """

# C · 浑浊度分档路由

## 1. 动机

v1.0 的结论很明确：

- 清水：A 分支更好（25.84 vs 25.12）
- 浑浊：B 分支远好（32.99 vs 22.78）

那就别硬选一个，**先判断再选**。

## 2. 实现方式

1. 取增强前的原图，算三个极便宜的统计量：
   - 蓝红通道均值比 `B̄/R̄`
   - 暗通道均值
   - 灰度标准差
2. 用一个 3 层的小网络做二分类，参数量不到 1 万
3. 判为清水 → 走 A 的通道补偿；判为浑浊 → 走 B 的散射复原

路由本身的开销可以忽略，这是它能用的前提。

## 3. 结果

| 指标 | 数值 |
|---|---:|
| 路由准确率 | 0.931 |
| 路由耗时 | 1.2 ms/张 |
| 综合 PSNR | 31.47 |
| 下游 mAP@0.5 | 0.447 |

综合指标比单用任一分支都高，说明分档这件事本身是有收益的。

## 4. 当前卡点

> 阈值和二分类的标签都是按人工标注的水体类型定的，**没有一个客观的浑浊度标尺**。

这导致两个问题：

1. 换个数据集，这个分类器大概率直接失效
2. 说"准确率 0.931"其实是在说"和人判断的一致率"，不是和真值的一致率

下一步要么找到可量化的浑浊度定义，要么改成无监督聚类。
"""
})

p1["versions"][1]["branches"].append({
  "slug": "joint-finettune",
  "content": fm(
      title="D · 端到端联合微调",
      order=2,
      status="planned",
      src="C · 浑浊度分档路由",
      dataset="CoralDemo-S",
      summary="放弃分档，直接把增强网络和检测器接起来联合训练，看端到端是否比分档更好。",
      metrics={"下游mAP": "待测"},
      tags=["端到端", "待跑"],
      date="2026-11-22",
  ) + """

# D · 端到端联合微调

## 1. 想验证什么

C 分支的分档方案是"人工拆解"的产物：先增强，再检测，中间隔着一道墙。
如果让检测损失直接指导增强网络，会不会自动学出比人工分档更好的策略？

## 2. 计划做法

1. 冻结检测器主干，只放开检测头，先让增强网络适应检测器的输入分布
2. 再整体解冻，用很小的学习率联合微调
3. 对照：C 分档方案、B 单分支、不增强直接检测

## 3. 当前状态

**还没开始跑。** 先把对照组的数字补齐再动手，否则跑出来也不知道跟谁比。

## 4. 预判的风险

- 检测损失对像素级质量没有约束，可能增强出"检测器喜欢但人看着难看"的结果
- 小数据集上联合训练容易过拟合，需要严格控制解冻范围

> 如果真出现第一条，那就是个有意思的发现：**"对人好看"和"对机器好用"可以解耦**。
> 这本身比多涨一个点更值得写。
"""
})

projects.append(p1)

# ============ 课题 2 ============
p2 = {
  "slug": "shallow-restore",
  "content": fm(
      title="浅海浑浊水体复原（示例）",
      order=2,
      status="active",
      summary="另一条演示线：专注于高浑浊场景的复原，展示同一工具下多个课题并存的样子。",
      tags=["示例", "去雾", "浑浊"],
      date="2026-11-12",
  ) + """

# 浅海浑浊水体复原（示例）

> 同样是**演示数据**。这个课题刻意做得比 Coral-Net 简单，用来对比"课题之间颗粒度不同"时界面的表现。

## 定位

只做一件事：**高浑浊水体的对比度恢复**。

不碰色彩、不碰下游任务，把问题收窄到一个点，好处是所有精力都能放在一个指标上。

## 与 Coral-Net 的关系

Coral-Net 的 B 分支也做散射复原，但它是"顺带做"。
这个课题是"专门做"，所以敢用更重的方法、跑更长的训练。
两边可以互相借代码，但结论不能直接搬——数据集不一样。
""",
  "versions": []
}

p2["versions"].append({
  "slug": "v0.1-baseline",
  "content": fm(
      title="0.1 · 暗通道基线",
      order=1,
      status="done",
      summary="先用最经典的暗通道先验跑通全流程，拿到一个能复现的起点。",
      tags=["基线"],
      date="2026-11-13",
  ) + """

# 0.1 · 暗通道基线

## 版本目标

不追求效果，追求**流程能跑通、结果能复现**。

## 并行分支说明

```
dark-channel   ← 经典方法，实现简单，作为下限
```

第一版只有一条分支，这样能把注意力放在把流程钉死上。

## 本版结论

暗通道在浑浊数据上确实能拉开对比度，但颜色会整体发暗、发灰。
这正好说明后面需要专门处理**颜色与亮度的一致性**。
""",
  "branches": []
})

p2["versions"][0]["branches"].append({
  "slug": "dark-channel",
  "content": fm(
      title="暗通道先验复原",
      order=1,
      status="done",
      src="原始数据",
      dataset="TurbidDemo",
      summary="标准暗通道去雾流程，实现简单，作为浑浊复原的下限对照。",
      metrics={"PSNR": "20.14", "SSIM": "0.741", "对比度增益": "1.62"},
      tags=["基线", "先验"],
      date="2026-11-14",
  ) + """

# 暗通道先验复原

## 1. 方法

暗通道先验的核心观察：无雾的自然图像里，总有一个通道在某些像素上非常暗。
水下散射相当于加了雾，所以这个假设被破坏，破坏程度可以用来估透射率。

$$t(x) = 1 - \omega \cdot \min_{c}\left(\min_{y \in \Omega(x)} \frac{I^c(y)}{A^c}\right)$$

`ω` 留一点残余雾（通常取 0.95），避免恢复过度。

## 2. 结果

| 指标 | 数值 |
|---|---:|
| PSNR | 20.14 |
| SSIM | 0.741 |
| 对比度增益 | 1.62× |

## 3. 已知问题

> 恢复后整体偏暗偏灰，颜色一致性差。

这是暗通道的固有缺陷：它只管"把雾去掉"，不管"去完还像不像原来"。
要修这个，得引入颜色约束，而不是继续调 `ω`。
"""
})

p2["versions"].append({
  "slug": "v0.2-color-constraint",
  "content": fm(
      title="0.2 · 引入颜色一致性约束",
      order=2,
      status="running",
      summary="在暗通道的基础上加一条颜色一致性损失，压制恢复后的偏灰问题。",
      tags=["颜色约束", "进行中"],
      date="2026-11-25",
  ) + """

# 0.2 · 引入颜色一致性约束

## 版本目标

修 0.1 留下的偏灰问题，同时**不牺牲**已经拿到的对比度增益。

## 相对上一版的改动

从纯先验方法改成"先验给初值 + 网络做精修"。

## 并行分支说明

```
gray-fix   ← 直接加颜色损失，最朴素的解法
```

## 当前进度

`gray-fix` 正在跑，初步看偏灰问题缓解了，但对比度增益掉了一些。
这是典型的此消彼长，需要找平衡点。
""",
  "branches": []
})

p2["versions"][1]["branches"].append({
  "slug": "gray-fix",
  "content": fm(
      title="颜色一致性精修",
      order=1,
      status="running",
      src="暗通道先验复原",
      dataset="TurbidDemo",
      summary="用一个轻量网络在暗通道结果上做颜色精修，目标是压掉偏灰而不损失对比度。",
      metrics={"PSNR": "22.03", "SSIM": "0.796", "对比度增益": "1.44"},
      tags=["精修", "颜色"],
      date="2026-11-26",
  ) + """

# 颜色一致性精修

## 1. 思路

暗通道已经把雾去掉了，剩下的问题是**颜色不准**。
既然雾已经没了，就没必要重新估透射率，只要在结果图上做一次"颜色校正"就够了。

这样做的代价小得多，也不会把已经恢复出来的细节再破坏一次。

## 2. 损失设计

$$L = L_{1} + \lambda_{c} L_{color} + \lambda_{s} L_{struct}$$

- `L1`：和参考图的逐像素误差
- `L_color`：在 Lab 空间约束 `a/b` 通道的分布，防止偏色
- `L_struct`：结构相似性，防止过平滑

## 3. 当前结果（未跑完）

| 指标 | 0.1 基线 | 当前 |
|---|---:|---:|
| PSNR | 20.14 | 22.03 |
| SSIM | 0.741 | 0.796 |
| 对比度增益 | 1.62× | 1.44× |

PSNR 和 SSIM 都涨了，但**对比度增益退了一步**。

## 4. 正在纠结的点

对比度增益从 1.62 掉到 1.44，可能是：

1. 颜色约束确实和对比度有冲突，需要调 `λ`
2. 也可能是网络把噪声当成颜色信息一起压掉了

> 下一步：固定网络，扫一遍 `λ_c` 看是不是存在一个两边都不错的点。
> 如果扫完发现确实是单调的此消彼长，那就得承认这是固有取舍，别硬找。
"""
})

projects.append(p2)

# ============ 课题 3 ============
p3 = {
  "slug": "edge-deploy",
  "content": fm(
      title="增强模型边缘部署（示例）",
      order=3,
      status="paused",
      summary="第三个演示课题，展示「暂停」状态和只有一条版本的精简结构。",
      tags=["示例", "部署", "轻量化"],
      date="2026-11-28",
  ) + """

# 增强模型边缘部署（示例）

> 演示数据。这个课题当前是**暂停**状态，用来展示非活跃课题在界面上的样子。

## 为什么暂停

前面的课题还在调指标，模型结构随时可能变。
现在做量化部署，等于给一个还没定型的东西做优化——很可能白做。

所以显式停在这里，等 Coral-Net 的 v2.0 出结论再继续。

## 已经确认的事

- 目标设备是 Jetson 级别的板子，算力有限
- 增强网络本身参数量不大，瓶颈在**高分辨率推理的显存**
- 分块推理是绕不开的，需要处理块间接缝
""",
  "versions": []
}

p3["versions"].append({
  "slug": "v0.1-profiling",
  "content": fm(
      title="0.1 · 性能剖析",
      order=1,
      status="paused",
      summary="先测清楚瓶颈在哪，再决定优化什么。这一步不产出模型，只产出数字。",
      tags=["性能", "剖析"],
      date="2026-11-29",
  ) + """

# 0.1 · 性能剖析

## 版本目标

在动手优化之前，先回答一个朴素的问题：**时间到底花在哪了？**

## 并行分支说明

```
bottleneck   ← 分阶段计时，找出真正的瓶颈
```

只有一条分支，因为这一步本质上是一次测量，不是一次设计。

## 本版结论（初步）

瓶颈不在卷积计算，而在**高分辨率特征图的内存搬运**。
这意味着优化方向应该是降分辨率或分块，而不是换更小的骨干网络。
""",
  "branches": []
})

p3["versions"][0]["branches"].append({
  "slug": "bottleneck",
  "content": fm(
      title="分阶段耗时剖析",
      order=1,
      status="paused",
      src="原始数据",
      dataset="TurbidDemo",
      summary="把推理流程拆成若干段分别计时，定位真正的性能瓶颈。",
      metrics={"总耗时": "412ms", "卷积占比": "31%", "内存搬运占比": "52%"},
      tags=["剖析", "性能"],
      date="2026-11-30",
  ) + """

# 分阶段耗时剖析

## 1. 做法

把一次完整推理拆成六段分别计时：

1. 预处理（读图、归一化）
2. 编码器前向
3. 瓶颈层前向
4. 解码器前向
5. 后处理（裁剪、还原到原分辨率）
6. 框架开销

每段单独计时，避免用总时间反推。

## 2. 结果

| 阶段 | 耗时 | 占比 |
|---|---:|---:|
| 预处理 | 38 ms | 9% |
| 编码器 | 71 ms | 17% |
| 瓶颈层 | 58 ms | 14% |
| 解码器 | 82 ms | 20% |
| 后处理 | 41 ms | 10% |
| **内存搬运** | **122 ms** | **52%** |

## 3. 出乎意料的发现

卷积计算加起来只占 31%，**一半以上的时间花在搬运数据上**。

这和直觉相反：大家的注意力通常在"换更轻的骨干网络"，
但在这块板子上，内存带宽才是真正的墙。

## 4. 这条分支的结论

> 优化方向确定为**减少高分辨率特征图的往返搬运**，具体是分块推理 + 块间重叠。

换骨干网络这条路暂时不走了，收益上限太低。

## 5. 未完成的部分

分块推理的接缝处理还没做。这块一旦处理不好，
会在块边界产生可见的亮度跳变，比整体慢一点更影响观感。
"""
})

projects.append(p3)

# ============================================================
# 用户与多用户示例数据
# ============================================================
import hashlib

def plan_hash(text):
    """与后端 Texts.planHash 一致：去掉 front matter、归一化后 sha256 前 12 位。"""
    src = text.replace("\r\n", "\n")
    if src.startswith("---\n"):
        end = src.find("\n---", 4)
        if end != -1:
            body = src[end + 4:]
            if body.startswith("\n"):
                body = body[1:]
        else:
            body = src
    else:
        body = src
    norm = "\n".join(line.rstrip() for line in body.split("\n")).strip()
    return hashlib.sha256(norm.encode("utf-8")).hexdigest()[:12]

def branch(slug, title, order, status, summary, body, metrics=None, tags=None, date=None, src=None, dataset=None):
    m = dict(title=title, order=order, status=status, summary=summary, tags=tags or ["示例"])
    if metrics:
        m["metrics"] = metrics
    if date:
        m["date"] = date
    if src:
        m["src"] = src
    if dataset:
        m["dataset"] = dataset
    return {"slug": slug, "content": fm(**m) + "\n\n" + body.strip() + "\n"}

def version(slug, title, order, status, summary, body, branches=None):
    return {"slug": slug, "content": fm(title=title, order=order, status=status, summary=summary, tags=["示例"]) + "\n\n" + body.strip() + "\n",
            "branches": branches or []}

def project(slug, owner, title, order, status, summary, body, versions):
    return {"slug": slug, "owner": owner,
            "content": fm(title=title, order=order, status=status, summary=summary, tags=["示例"], date="2026-11-20") + "\n\n" + body.strip() + "\n",
            "versions": versions}

# 原有三个课题归到王浩名下
for p_ in projects:
    p_["owner"] = "wanghao"

# ---------- 沈静（陈静）的水母分割增强课题 ----------
p4 = project(
    "jellyfish-seg", "chenjing",
    "水母目标分割增强（示例）", 1, "active",
    "面向水母检测与分割任务的水下图像增强示例课题，演示学生独立的空间与共享增强策略。",
    """
# 水母目标分割增强（示例）

> 这是陈静的示例课题。水母在蓝绿背景下对比度低，直接分割容易漏检。

## 要解决的问题

水母目标与背景颜色接近，分割网络在原始图像上的 mAP 较低。
本课题尝试用增强作为预处理，观察是否能把分割指标拉上来。
""",
    [
        version("v1.0-baseline", "1.0 · 基线增强", 1, "done", "先用经典算法建立基线。", """
# 1.0 · 基线增强

## 版本目标
建立可复现的基线，后续改进都以它为参照。

## 并行分支说明
- `color-prior`：颜色先验增强
- `edge-enhance`：边缘增强
""", branches=[
            branch("color-prior", "A · 颜色先验增强", 1, "done", "用灰度世界假设做颜色恢复。",
                   """
# A · 颜色先验增强

## 方法
采用灰度世界假设校正偏色，再进行 CLAHE 提升局部对比度。

## 结果

| 指标 | 数值 |
|---|---:|
| mIoU | 0.712 |
| Dice | 0.801 |
""", metrics={"mIoU": "0.712", "Dice": "0.801"}, date="2026-11-21"),
            branch("edge-enhance", "B · 边缘增强", 2, "done", "在颜色校正之后加强边缘细节。",
                   """
# B · 边缘增强

## 方法
使用拉普拉斯算子增强水母轮廓，再送入分割网络。

## 结果

| 指标 | 数值 |
|---|---:|
| mIoU | 0.734 |
| Dice | 0.819 |
""", metrics={"mIoU": "0.734", "Dice": "0.819"}, date="2026-11-23"),
        ]),
        version("v1.1-joint", "1.1 · 联合训练", 2, "active", "把增强网络与分割损失联合起来训练。", """
# 1.1 · 联合训练

## 版本目标
让分割损失直接指导增强参数，减少人工设计的预处理分支。

## 进行中的分支
- `joint-train`：联合训练
""", branches=[
            branch("joint-train", "C · 端到端联合训练", 1, "running", "增强网络 + 分割网络端到端优化。",
                   """
# C · 端到端联合训练

## 当前进度
完成数据加载与主干冻结实验，正在调整学习率。

## 初步结果
验证集 mIoU 0.741（尚未收敛）。
""", metrics={"mIoU": "0.741"}, date="2026-12-01"),
        ]),
    ])
projects.append(p4)

# ---------- 刘洋的海草床复原课题 ----------
p5 = project(
    "seagrass-restore", "liuyang",
    "海草床影像复原（示例）", 1, "active",
    "面向海草床生态监测的水下影像复原示例课题。",
    """
# 海草床影像复原（示例）

> 这是刘洋的示例课题。海草床颜色偏绿，复原时要避免过度校正导致植被失真。

## 目标
在保持海草颜色的前提下恢复对比度与清晰度。
""",
    [
        version("v1.0-physical", "1.0 · 物理模型复原", 1, "done", "基于水下成像物理模型的复原。", """
# 1.0 · 物理模型复原

## 版本目标
用物理模型建立基线。

## 并行分支说明
- `udcp`：UDCP 方法复现
- `red-channel`：红通道补偿
""", branches=[
            branch("udcp", "A · UDCP 复现", 1, "done", "复现 UDCP 的透射率估计流程。",
                   """
# A · UDCP 复现

## 结果

| 指标 | 数值 |
|---|---:|
| PSNR | 22.18 |
| SSIM | 0.781 |
""", metrics={"PSNR": "22.18", "SSIM": "0.781"}, date="2026-11-18"),
            branch("red-channel", "B · 红通道补偿", 2, "done", "针对红通道衰减做线性补偿。",
                   """
# B · 红通道补偿

## 结果

| 指标 | 数值 |
|---|---:|
| PSNR | 23.05 |
| SSIM | 0.803 |
""", metrics={"PSNR": "23.05", "SSIM": "0.803"}, date="2026-11-19"),
        ]),
        version("v1.1-perceptual", "1.1 · 感知质量优化", 2, "active", "引入感知损失改善观感。", """
# 1.1 · 感知质量优化

## 版本目标
在物理复原基础上加入感知损失，减轻结果发灰的问题。
""", branches=[
            branch("perceptual-loss", "C · 感知损失约束", 1, "active", "加入感知损失，改善颜色与纹理。",
                   """
# C · 感知损失约束

## 当前结果

| 指标 | 数值 |
|---|---:|
| PSNR | 23.41 |
| SSIM | 0.812 |
| UIQM | 2.96 |
""", metrics={"PSNR": "23.41", "SSIM": "0.812", "UIQM": "2.96"}, date="2026-12-02"),
        ]),
    ])
projects.append(p5)

# ---------- 赵雪的低照度水下增强课题 ----------
p6 = project(
    "lowlight-uie", "zhaoxue",
    "低照度水下增强（示例）", 1, "active",
    "面向夜间或深水低照度场景的水下图像增强示例课题。",
    """
# 低照度水下增强（示例）

> 这是赵雪的示例课题。低照度条件下噪声与信号混杂，直接提亮会放大噪声。

## 目标
在抑制噪声的同时恢复可用的亮度与色彩。
""",
    [
        version("v0.1-prototype", "0.1 · 原型验证", 1, "active", "先验证两条低照度增强路线的可行性。", """
# 0.1 · 原型验证

## 版本目标
对 Retinex 类方法与零参考深度曲线估计方法做初步对比。

## 并行分支说明
- `retinex`：Retinex 分解
- `zero-dce`：零参考曲线估计
""", branches=[
            branch("retinex", "A · Retinex 分解", 1, "active", "多尺度 Retinex 提升亮度。",
                   """
# A · Retinex 分解

## 初步结果

| 指标 | 数值 |
|---|---:|
| 亮度提升 | 1.82x |
| UIQM | 2.31 |
""", metrics={"亮度提升": "1.82x", "UIQM": "2.31"}, date="2026-12-03"),
            branch("zero-dce", "B · 零参考曲线估计", 2, "planned", "用零参考网络学习亮度调整曲线。",
                   """
# B · 零参考曲线估计

## 状态
计划中：等待算力资源占用结束后开始实验。
""", metrics={"UIQM": "待测"}, date="2026-12-05"),
        ]),
    ])
projects.append(p6)

# ---------- 张伟导师的课题 ----------
p7 = project(
    "uie-survey", "zhangwei",
    "水下增强评测基准综述（导师课题）", 1, "active",
    "导师张伟的示例课题：梳理水下图像增强的评价指标与公开数据集。",
    """
# 水下增强评测基准综述（导师课题）

> 这是导师张伟的示例课题，用于演示导师也有自己的实验管理空间。

## 目标
整理常用全参考/无参考指标，形成可复用的评测清单。
""",
    [
        version("v1.0-taxonomy", "1.0 · 方法与指标分类", 1, "active", "建立方法分类与指标对照表。", """
# 1.0 · 方法与指标分类

## 版本目标
整理主流方法的类别与对应的评价指标。

## 并行分支说明
- `method-taxonomy`：方法分类
- `metric-review`：指标评述
""", branches=[
            branch("method-taxonomy", "A · 方法分类体系", 1, "active", "按物理模型/学习式/混合式三类梳理方法。",
                   """
# A · 方法分类体系

## 进展
已完成物理模型类方法的整理，正在补充学习式方法。
""", metrics={"已整理方法": "37"}, date="2026-11-28"),
            branch("metric-review", "B · 评价指标评述", 2, "active", "对比 PSNR/SSIM/UIQM 等指标的适用边界。",
                   """
# B · 评价指标评述

## 进展
发现多个数据集上 SSIM 与主观打分相关性偏低，需要分场景讨论。
""", metrics={"已评述指标": "6"}, date="2026-12-01"),
        ]),
    ])
projects.append(p7)

# ---------- 李敏导师的课题 ----------
p8 = project(
    "temporal-uie", "limin",
    "视频水下增强时序一致性（导师课题）", 1, "active",
    "导师李敏的示例课题：研究逐帧增强带来的闪烁问题。",
    """
# 视频水下增强时序一致性（导师课题）

> 这是导师李敏的示例课题，用于演示导师自己的实验管理空间。

## 目标
比较逐帧增强与光流约束方法在时序一致性上的差异。
""",
    [
        version("v1.0-frame", "1.0 · 逐帧与光流对比", 1, "active", "建立时序一致性的基线测量。", """
# 1.0 · 逐帧与光流对比

## 版本目标
量化逐帧增强的闪烁程度，并验证光流约束是否缓解。

## 并行分支说明
- `frame-consistency`：逐帧一致性测量
- `optical-flow`：光流约束
""", branches=[
            branch("frame-consistency", "A · 逐帧一致性测量", 1, "active", "逐帧增强后计算相邻帧的时序误差。",
                   """
# A · 逐帧一致性测量

## 初步结果

| 指标 | 数值 |
|---|---:|
| 时序误差 | 0.084 |
| 闪烁评分 | 0.61 |
""", metrics={"时序误差": "0.084", "闪烁评分": "0.61"}, date="2026-11-29"),
            branch("optical-flow", "B · 光流约束", 2, "done", "用光流一致性损失约束相邻帧增强结果。",
                   """
# B · 光流约束

## 结果

| 指标 | 数值 |
|---|---:|
| 时序误差 | 0.041 |
| 闪烁评分 | 0.29 |
""", metrics={"时序误差": "0.041", "闪烁评分": "0.29"}, date="2026-12-02"),
        ]),
    ])
projects.append(p8)

# ---------- 用户 ----------
users = [
    {"username": "admin", "password": "admin123", "displayName": "系统管理员", "role": "ADMIN", "email": "admin@uie.local"},
    {"username": "zhangwei", "password": "123456", "displayName": "张伟 教授", "role": "MENTOR", "email": "zhangwei@uie.local"},
    {"username": "limin", "password": "123456", "displayName": "李敏 教授", "role": "MENTOR", "email": "limin@uie.local"},
    {"username": "wanghao", "password": "123456", "displayName": "王浩", "role": "STUDENT", "mentor": "zhangwei", "email": "wanghao@uie.local"},
    {"username": "chenjing", "password": "123456", "displayName": "陈静", "role": "STUDENT", "mentor": "zhangwei", "email": "chenjing@uie.local"},
    {"username": "liuyang", "password": "123456", "displayName": "刘洋", "role": "STUDENT", "mentor": "limin", "email": "liuyang@uie.local"},
    {"username": "zhaoxue", "password": "123456", "displayName": "赵雪", "role": "STUDENT", "mentor": "limin", "email": "zhaoxue@uie.local"},
    {"username": "sunqi", "password": "123456", "displayName": "孙琦", "role": "STUDENT", "mentor": "limin", "email": "sunqi@uie.local", "enabled": False},
]

# ---------- 中转站示例工单 ----------
tickets = []

# 1) 王浩：散射感知分支，方案/报告/分析齐全，验身通过，状态 TO_WEB
plan1 = fm(title="散射模型按通道处理", order=1, date="2026-11-25") + """

## 目标
把水下成像模型的透射率按 R/G/B 三个通道分别估计，替代统一增益。

## 步骤
1. 暗通道粗估透射率
2. 按通道精修 t_R / t_G / t_B
3. 背景光去白点保护
4. 反解 J 并做噪声抑制
"""
h1 = plan_hash(plan1)
report1 = fm(title="散射感知联合复原实验报告", plan_hash=h1, date="2026-11-28") + """

## 结果
- 浑浊子集 PSNR 32.99，SSIM 0.929
- 清水子集 PSNR 25.12，略低于基线 25.84

## 结论
散射建模在浑浊场景有效，但清水场景会引入估计误差。
"""
review1 = fm(title="分析与下一步", order=1, date="2026-11-29") + """

## 结论
按浑浊程度决定是否启用散射建模。下一步实现浑浊度分档路由。
"""
tickets.append({
    "owner": "wanghao", "model": "coral-net", "branch": "scatter-aware",
    "branchPath": "projects/coral-net/v1.0-color/branches/scatter-aware.md",
    "seq": 1, "status": "TO_WEB", "archived": False,
    "plan": plan1, "report": report1, "review": review1,
})

# 2) 王浩：浑浊度路由分支，只有方案，状态 TO_DESKTOP
plan2 = fm(title="浑浊度分档路由方案", order=1, date="2026-12-02") + """

## 目标
用轻量分类器判断输入属于清水还是浑浊，再选择增强路径。

## 特征
- 蓝红通道均值比
- 暗通道均值
- 灰度标准差

## 验收
路由准确率不低于 0.90，附加耗时不超过 2ms/张。
"""
tickets.append({
    "owner": "wanghao", "model": "coral-net", "branch": "turbidity-router",
    "branchPath": "projects/coral-net/v2.0-downstream/branches/turbidity-router.md",
    "seq": 1, "status": "TO_DESKTOP", "archived": False,
    "plan": plan2, "report": "", "review": "",
})

# 3) 王浩：颜色一致性分支，报告哈希不符（演示标红提醒），状态 DESKTOP_DONE
plan3 = fm(title="颜色一致性约束方案", order=1, date="2026-11-20") + """

## 目标
在暗通道结果上增加 Lab 空间的颜色约束，抑制偏灰。

## 损失
L1 + λ_color * L_color + λ_struct * L_struct
"""
report3 = fm(title="颜色一致性实验报告", plan_hash="deadbeef1234", date="2026-11-24") + """

## 结果
PSNR 22.03，SSIM 0.796，对比度增益 1.44。
"""
tickets.append({
    "owner": "wanghao", "model": "shallow-restore", "branch": "gray-fix",
    "branchPath": "projects/shallow-restore/v0.2-color-constraint/branches/gray-fix.md",
    "seq": 1, "status": "DESKTOP_DONE", "archived": False,
    "plan": plan3, "report": report3, "review": "",
})

# 4) 陈静：联合训练分支，只有方案，状态 TO_DESKTOP
plan4 = fm(title="端到端联合训练方案", order=1, date="2026-12-03") + """

## 目标
冻结分割主干，训练增强网络，再小学习率联合微调。

## 对照
与颜色先验增强、边缘增强两条分支比较 mIoU。
"""
tickets.append({
    "owner": "chenjing", "model": "jellyfish-seg", "branch": "joint-train",
    "branchPath": "projects/jellyfish-seg/v1.1-joint/branches/joint-train.md",
    "seq": 1, "status": "TO_DESKTOP", "archived": False,
    "plan": plan4, "report": "", "review": "",
})

# 5) 刘洋：感知损失分支，三件齐全，已归档
plan5 = fm(title="感知损失约束方案", order=1, date="2026-11-30") + """

## 目标
在物理复原后加入感知损失，改善发灰与纹理模糊。

## 指标
PSNR、SSIM、UIQM 三项同时记录。
"""
h5 = plan_hash(plan5)
report5 = fm(title="感知损失实验报告", plan_hash=h5, date="2026-12-02") + """

## 结果
PSNR 23.41，SSIM 0.812，UIQM 2.96，较基线全面小幅提升。
"""
review5 = fm(title="分析与下一步", order=1, date="2026-12-04") + """

## 结论
感知损失有效，但 PSNR 提升有限，建议同步报告 UIQM 并做主观对比。
"""
tickets.append({
    "owner": "liuyang", "model": "seagrass-restore", "branch": "perceptual-loss",
    "branchPath": "projects/seagrass-restore/v1.1-perceptual/branches/perceptual-loss.md",
    "seq": 1, "status": "ARCHIVED", "archived": True,
    "plan": plan5, "report": report5, "review": review5,
})

# 6) 张伟导师：指标评述分支，只有方案，状态 TO_DESKTOP
plan6 = fm(title="评价指标评述计划", order=1, date="2026-12-01") + """

## 目标
梳理 PSNR/SSIM/UIQM/CIEDE2000 等指标的适用边界，并给出分场景推荐。

## 产出
一份指标对照表与一页总结。
"""
tickets.append({
    "owner": "zhangwei", "model": "uie-survey", "branch": "metric-review",
    "branchPath": "projects/uie-survey/v1.0-taxonomy/branches/metric-review.md",
    "seq": 1, "status": "TO_DESKTOP", "archived": False,
    "plan": plan6, "report": "", "review": "",
})

# 7) 李敏导师：逐帧一致性分支，方案+报告，状态 DESKTOP_DONE
plan7 = fm(title="逐帧一致性测量方案", order=1, date="2026-11-29") + """

## 目标
度量逐帧增强的闪烁程度，并验证光流约束的改善幅度。

## 指标
相邻帧时序误差与闪烁评分。
"""
report7 = fm(title="逐帧一致性测量报告", plan_hash=plan_hash(plan7), date="2026-12-02") + """

## 结果
逐帧时序误差 0.084，光流约束后降至 0.041；闪烁评分从 0.61 降到 0.29。
"""
tickets.append({
    "owner": "limin", "model": "temporal-uie", "branch": "frame-consistency",
    "branchPath": "projects/temporal-uie/v1.0-frame/branches/frame-consistency.md",
    "seq": 1, "status": "DESKTOP_DONE", "archived": False,
    "plan": plan7, "report": report7, "review": "",
})

# ---------- 超级管理员：巡检演示与异常复核 ----------
# 直接从课题树取得版本和分支，避免回合路径与目录树不一致。
harbor = project(
    "harbor-sign", "admin", "港池巡检 · 铭牌辨读（示例）", 1, "active",
    "从补光反光到端侧部署，跟踪 200 张铭牌的整牌识别率与处理耗时。",
    """
# 港池巡检 · 铭牌辨读

> 教学示例。图像、设备与测量值均为模拟数据。

巡检机器人靠近闸门时，灯光会在金属铭牌上留下白斑。值班员需要读出完整编号，漏一个字符也要回看录像。

## 怎样判定改进

固定 200 张图，其中 80 张有强反光，120 张为普通光照。沿用同一个识别器，逐张比对整串编号。整牌识别率至少达到 90%，部署后每帧耗时的第 95 百分位数不超过 20 ms。

## 复盘顺序

1. 打开「局部高光保护」，对照回合 001 和 002，查看阈值调整挽回了哪些编号。
2. 与「全局增益基线」比较，确认普通光照下的表现没有下降。
3. 在 2.0 版查看量化报告。夜间回放尚未执行，白天数据不能代替夜间验收。
""", [])
clarity = version("v1.0-clarity", "1.0 · 反光抑制", 1, "done",
                  "固定识别器，只改变高光区域的增强方式。", """
# 反光抑制

| 方案 | 强反光读对 | 普通光读对 | 整牌识别率 |
|---|---:|---:|---:|
| 全局增益 | 48/80 | 110/120 | 79% |
| 局部保护 001 | 64/80 | 110/120 | 87% |
| 局部保护 002 | 72/80 | 110/120 | 91% |

新增的 24 次正确识别全部来自强反光组。保留回合 002 的参数，进入端侧测试。
""")
clarity["branches"] = [
    branch("glare-mask", "局部高光保护", 1, "done",
           "两轮调整后读对 182 张，比全局增益多读对 24 张。", """
# 局部高光保护

## 为什么要再做一轮

第一轮只保护亮度达到 245 的像素。检查误读样本时发现，白斑外沿的细笔画已经发白，亮度却只有 230 至 244。第二轮把阈值降到 230，其余参数保持不变。

| 回合 | 阈值 | 读对张数 | 识别率 | P95 耗时 |
|---|---:|---:|---:|---:|
| 001 | 245 | 174 | 87% | 22 ms |
| 002 | 230 | 182 | 91% | 23 ms |

## 决定

将阈值 230 交给部署组。当前耗时超过预算 3 ms，下一版先尝试 INT8 量化。两个回合的方案、报告与分析均可在下方查阅。
""", metrics={"识别率(%)": "91", "读对(张)": "182", "P95(ms)": "23"},
           tags=["高光保护", "阈值复核"], date="2026-12-05", src="全局增益基线", dataset="Pier-200"),
    branch("global-gain", "全局增益基线", 2, "done",
           "统一提亮后，强反光组仍有 32 张铭牌读错。", """
# 全局增益基线

将亮度乘以 1.4，再截断到 255。普通光照下有 110 张读对，强反光下只有 48 张读对。

## 失败样本

样本 P-037 的编号末位为 8，白斑盖住上半部后被误读为 6。对照原图仍能辨认上沿，说明提亮时需要单独保护高光。
""", metrics={"识别率(%)": "79", "读对(张)": "158", "P95(ms)": "12"},
           tags=["基线", "误读"], date="2026-11-26", src="原始图像", dataset="Pier-200"),
]
edge = version("v2.0-edge", "2.0 · 端侧验收", 2, "active",
               "先用白天样本检查量化损失，再独立验证夜间表现。", """
# 端侧验收

将 1.0 的高光保护参数固定在 230，识别器与图像顺序保持一致。

- 白天回放已交报告，待复核两张新增误读的图片。
- 夜间回放使用独立的 60 张图，尚未收件。两组结果分别记录。
""")
edge["branches"] = [
    branch("int8-calib", "INT8 量化复核", 1, "running",
           "每帧 P95 降到 16 ms，需复核新增的两次误读。", """
# INT8 量化复核

| 精度 | 读对张数 | 识别率 | P95 耗时 |
|---|---:|---:|---:|
| 浮点 | 182 | 91% | 23 ms |
| INT8 | 180 | 90% | 16 ms |

量化后每帧节约 7 ms。请复核 P-041 和 P-176 的小字号区域，再决定是否接受一个百分点的下降。
""", metrics={"识别率(%)": "90", "读对(张)": "180", "P95(ms)": "16"},
           tags=["量化", "部署"], date="2026-12-09", src="局部高光保护", dataset="Pier-200"),
    branch("night-replay", "夜间回放", 2, "planned",
           "待执行 60 张夜间图像的独立验收。", """
# 夜间回放

按直射灯、侧光、弱光各选 20 张，逐组记录读错的编号与 P95 耗时。每组至少读对 18 张，且每组 P95 不超过 20 ms 才通过。

## 待交付

交回分组结果表和误读样本清单。当前只有方案，尚无测量值。
""", tags=["夜间", "待执行"], date="2026-12-10", src="INT8 量化复核", dataset="Pier-Night-60"),
]
harbor["versions"] = [clarity, edge]

video = project("buoy-video", "admin", "浮标视频 · 闪烁排查（示例）", 2, "active",
                "用同一段浮标视频对照两种增益策略，演示如何发现错投的报告。", """
# 浮标视频 · 闪烁排查

> 本课题使用模拟视频与虚构指标，供工单复核演练。

浪花经过镜头时，逐帧曝光补偿会让固定的浮标忽明忽暗。取连续 300 帧，在浮标白色区域记录亮度变化。

## 复核提示

「固定增益」已有完整记录。「运动门控」收到的报告引用了固定增益的方案。先核对方案哈希，错投数据不参与比较。
""", [])
stability = version("v1.0-stability", "1.0 · 亮度稳定性", 1, "active",
                    "固定取样区域，用相邻帧的平均亮度差衡量闪烁。", """
# 亮度稳定性

在同一个白色标记区取平均亮度，计算 299 对相邻帧的亮度差绝对值，再求均值。数值越低，亮度越稳定。

固定增益作为对照。运动门控的报告尚未通过验身，暂不下结论。
""")
stability["branches"] = [
    branch("fixed-gain", "固定增益", 1, "done", "冻结增益后，平均亮度差由 6.8 降至 3.2。", """
# 固定增益

用前 15 帧估计曝光增益并固定。平均亮度差下降，但进入阴影后的 26 帧明显偏暗。

下一步仅在浮标进入阴影时更新增益，观察闪烁是否反弹。
""", metrics={"平均亮度差": "3.2", "偏暗帧": "26"}, tags=["对照", "已归档"],
           date="2026-12-06", src="逐帧补偿", dataset="Buoy-300"),
    branch("motion-gate", "运动门控 · 错投演练", 2, "paused", "报告引用了固定增益的方案，暂停采纳结果。", """
# 运动门控 · 错投演练

## 异常原因

报告写明整段冻结增益，方案却要求连续 5 帧进入阴影才更新。工单故意附上另一条分支的报告，用于演示验身告警。

## 处理方式

保留当前方案，退回错投报告。执行端重新运行后，核对方案哈希与样本范围，再填写分析。此处不填入错投指标。
""", tags=["验身", "错投演练"], date="2026-12-11", src="固定增益", dataset="Buoy-300"),
]
video["versions"] = [stability]
projects.extend([harbor, video])


def admin_round(model, branch_slug, seq, date, title, plan, report="", review="",
                archived=False, report_source=None):
    ver, = (v for v in model["versions"] if any(b["slug"] == branch_slug for b in v["branches"]))
    plan_doc = fm(title=title + "方案", date=date) + "\n\n## 执行步骤\n" + plan + "\n"
    report_doc = ""
    if report:
        report_doc = fm(title=title + "报告", date=date, plan_hash=plan_hash(plan_doc))
        report_doc += "\n\n## 回放记录（模拟）\n" + report + "\n"
    if report_source:
        report_doc = report_source["report"]  # 保留原报告声明的哈希，演示错投
    status = "TO_WEB" if review else "DESKTOP_DONE" if report_doc else "TO_DESKTOP"
    ticket = {
        "owner": model["owner"], "model": model["slug"], "branch": branch_slug,
        "branchPath": f"projects/{model['slug']}/{ver['slug']}/branches/{branch_slug}.md",
        "seq": seq, "status": "ARCHIVED" if archived else status, "archived": archived,
        "plan": plan_doc, "report": report_doc,
        "review": fm(title=title + "分析", date=date) + "\n\n## 判断与下一步\n" + review + "\n" if review else "",
    }
    tickets.append(ticket)
    return ticket


admin_round(harbor, "global-gain", 1, "2026-11-26", "全局增益基线",
            "固定识别器，对 Pier-200 全部图像使用 1.4 倍增益。按整串编号计分，分开统计两种光照。",
            "强反光 48/80，普通光 110/120，合计 158/200。P95 为 12 ms。",
            "普通光下表现稳定，强反光组有 32 次误读。下一轮保护白斑周围的笔画。", archived=True)
admin_round(harbor, "glare-mask", 1, "2026-12-01", "高光阈值 245",
            "复用全局增益基线，在亮度达到 245 的区域停止提亮。记录识别率和误读位置。",
            "强反光 64/80，普通光 110/120，共 174/200。识别率 87%，P95 为 22 ms。",
            "还差 6 张才能达到 90%。检查白斑外沿发现亮度 230 至 244 的笔画仍被冲淡，下一轮把阈值降到 230。", archived=True)
admin_round(harbor, "glare-mask", 2, "2026-12-05", "高光阈值 230",
            "沿用回合 001 的 200 张图与识别器，仅将阈值从 245 调到 230。要求至少读对 180 张且普通光组不退步。",
            "强反光 72/80，普通光 110/120，共 182/200。识别率 91%，P95 为 23 ms。P-037 的末位已正确读成 8。",
            "较上一轮多读对 8 张，普通光组持平。冻结阈值 230，转入 2.0 版量化测试，目标是将 P95 降到 20 ms 以内。")
admin_round(harbor, "int8-calib", 1, "2026-12-09", "端侧量化",
            "用独立校准集导出 INT8 模型，固定高光阈值 230。在同一设备上回放 Pier-200，记录识别率和 P95。",
            "读对 180/200，识别率 90%，P95 为 16 ms。新增误读 P-041、P-176，均为小字号。")
admin_round(harbor, "night-replay", 1, "2026-12-10", "夜间分组回放",
            "加载量化模型。对直射灯、侧光、弱光各回放 20 张图，每组至少读对 18 张且 P95 不超过 20 ms。交回分组统计与误读编号。")
fixed = admin_round(video, "fixed-gain", 1, "2026-12-06", "固定增益",
                    "用前 15 帧估计增益，整段冻结。计算 Buoy-300 中浮标白色区域的相邻帧平均亮度差。",
                    "整段冻结增益，299 对相邻帧的平均亮度差为 3.2，逐帧补偿为 6.8。阴影段有 26 帧偏暗。",
                    "冻结增益可以抑制闪烁。需增加阴影触发条件，减少偏暗帧。", archived=True)
admin_round(video, "motion-gate", 1, "2026-12-11", "运动门控",
            "浮标连续 5 帧进入阴影才更新增益。报告中列出触发帧号、偏暗帧数与平均亮度差。",
            report_source=fixed)


# ---------- 输出 ----------
out = {"wipe": True, "users": users, "projects": projects, "tickets": tickets}
base = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
target = os.path.join(base, "backend", "src", "main", "resources", "seed", "experiments.json")
os.makedirs(os.path.dirname(target), exist_ok=True)
with open(target, "w", encoding="utf-8") as f:
    json.dump(out, f, ensure_ascii=False, indent=2)
print("WROTE", target)
print("users", len(users), "projects", len(projects),
      "versions", sum(len(p["versions"]) for p in projects),
      "branches", sum(len(v["branches"]) for p in projects for v in p["versions"]),
      "tickets", len(tickets))
