# 氖喵管家 × CodexBar — UI 与视觉设计规格（Screen 2 定制版）

目标设备：Redmi K60 Pro · HyperOS 3 · 1080×2400 · 密度约 2.75（440dpi）· 桌面 4 列网格。
参考截图：`v3_layout_review.png`，中间屏。壁纸是浅薰衣草紫/樱粉的梦幻插画，顶部偏亮；下方有 HyperOS 暗色磨砂文件夹（2×2 大文件夹实测约 156dp 见方，圆角约 22dp）。

## 0. 先说三个硬约束（会改变设计的地方）

1. **RemoteViews/Glance 做不了背景模糊。** 系统文件夹是实时模糊，小组件只能靠"半透明深梅紫填充 + 1dp 细描边 + 轻微上亮下暗渐变"来接近同样的观感。透明度取 65%：比文件夹稍深一点，这是有意为之。顶部壁纸偏亮，透明度再低，白字的对比度就不够了。
2. **第 1~2 行是左手拇指最难够到的区域**（6.67 英寸屏，单手握持时拇指上限大约在第 3 行）。所以卡片里最重要的按钮 **🎤 必须放在卡片左下角**，也就是离拇指最近的位置。右上角只放低频的"打开报告"入口；就算偶尔误触，代价也小。
3. **两张卡共用同一个背景 drawable**（`bg_neon_card.xml`），保证圆角、描边、透明度像素级一致。Glance 没有 border modifier，描边只能写在 drawable 里。

## 1. 共享设计 Token

### 1.1 颜色（ARGB）
| Token | 值 | 用途 |
|---|---|---|
| `card.fill.top` | `#B02C2236` | 小组件渐变顶部（69%） |
| `card.fill.bottom` | `#A61E1828` | 小组件渐变底部（65%） |
| `card.stroke` | `#24FFFFFF` | 1dp 内描边（14% 白） |
| `app.bg` | `#FF15111B` | App 底色 |
| `surface.1` | `#FF1F1927` | App 卡片 |
| `surface.2` | `#FF2A2234` | 输入框、选中态底、表头 |
| `outline` | `#FF3A3046` | App 分隔线、卡片描边 |
| `sheet.fill` | `#EB1E1826` | Quick-Ask 底部面板（92%） |
| `text.1` | `#FFF5F0FA` | 主文字 |
| `text.2` | `#B8E6DDF0` | 次要文字（72%） |
| `text.3` | `#80E6DDF0` | 辅助文字/倒计时（50%） |
| `fill.ghost` | `#1FFFFFFF` | 次按钮/进度轨道（12% 白） |
| `accent.neon` | `#FFC9A7FF` | 品牌薰衣草霓虹（Neon、主按钮） |
| `accent.sakura` | `#FFFF9EC7` | 樱粉（渐变尾、录音波形尾） |
| `accent.gpt` | `#FF7FE0C2` | GPT 额度条（薄荷） |
| `accent.gemini` | `#FF8AB4FF` | Gemini 额度条（长春花蓝） |
| `accent.h` | `#FF7FE0C2` | 氢基米 |
| `accent.c` | `#FF8AB4FF` | 碳基米 |
| `accent.opus` | `#FFFFB38A` | Opus |
| `state.idle` | `#FF9AE6B4` | 待命 |
| `state.run` | `#FFFFC37A` | 执行中；剩余额度 <30% |
| `state.err` | `#FFFF7A8A` | 失败/停止；剩余额度 <15% |
| `on.accent` | `#FF241A33` | 浅色 accent 上的深色文字 |

主按钮渐变：`accent.neon → accent.sakura`，方向 135°。**整套界面只有这一处用渐变**，其余全部纯色，避免显得廉价。

### 1.2 字体
用系统默认字体（HyperOS 上是 MiSans），不打包字体文件。数字一律开等宽数字：Compose 里设 `fontFeatureSettings = "tnum"`；Glance 不支持这个设置，就给数字文本固定宽度，防止跳字时布局抖动。

| 级别 | sp / 字重 | 场景 |
|---|---|---|
| Display | 22 / SemiBold | App 页面标题 |
| Title | 17 / SemiBold | 卡片标题、阅读器 H2 |
| Body | 15 / Regular，行高 1.55 | 正文、输入框 |
| Label | 13 / Medium | 按钮、Chip、小组件标题 |
| Caption | 11 / Regular | 时间戳、模型徽标 |
| Widget% | 18 / SemiBold | 额度百分比 |
| Micro | 10 / Medium | 小组件倒计时 |

### 1.3 尺寸
- 圆角：小组件 **22dp**；App 卡片 20dp；底部面板顶部 28dp；Chip 12dp；Pill 用 50% 圆角。
- 小组件内边距 **14dp**（四边一致）。App 页面水平边距 16dp，卡片间距 12dp。
- 触控目标：小组件内 ≥ 40dp（视觉上可以更小，但热区必须达到）；App 内 ≥ 48dp。
- 图标统一用 Material Symbols Rounded 矢量图，按状态着色。**不用 emoji 当按钮图标**（彩色 emoji 不能着色，会破坏整体色调）；emoji 只用在用户自定义的指令卡上。

### 1.4 `res/drawable/bg_neon_card.xml`
```xml
<shape android:shape="rectangle">
  <gradient android:angle="270" android:startColor="#B02C2236" android:endColor="#A61E1828"/>
  <stroke android:width="1dp" android:color="#24FFFFFF"/>
  <corners android:radius="22dp"/>
</shape>
```
用法：根容器写 `GlanceModifier.background(ImageProvider(R.drawable.bg_neon_card)).cornerRadius(22.dp)`。cornerRadius 负责在 API 31+ 上裁剪子元素。
另需 `bg_pill_primary.xml`（上述渐变，圆角 20dp）和 `bg_pill_ghost.xml`（`#1FFFFFFF` 纯色，圆角 20dp）。

## 2. Part 1 — Screen 2 顶部两张配对 2×2 小组件

两张卡都设 `SizeMode.Responsive(setOf(DpSize(110.dp,110.dp), DpSize(250.dp,110.dp), DpSize(250.dp,250.dp)))`。
appwidget-provider 配置：`minResizeWidth/Height=110dp`、`targetCellWidth/Height=2`、`resizeMode=horizontal|vertical`、`widgetCategory=home_screen`，并提供 `previewLayout`。
2×2 实际可用尺寸约 150~160dp 见方，扣掉 14dp 内边距后，内容区约 **124~132dp**。所有排版按 124dp 最坏情况验证不裁切。

### 2.1 左上 2×2 · 「氖喵管家」快捷卡（`NeonQuickWidget`）
```
┌──────────────────────────┐  14dp 内边距
│ ◉ 氖喵              ↗   │  头部 20dp：图标 16dp 着 accent.neon + "氖喵" Label/text.1；↗ 16dp 着 text.3，热区 32dp
│ ┌───────────┐            │  6dp
│ │● 待命·Neon │           │  状态 Pill 22dp：fill.ghost 底，圆点 6dp + Caption 11sp text.1
│ └───────────┘            │  4dp
│ 三平台比价已完成：京东    │  预览：Caption 11sp text.2，最多 2 行，末尾省略号
│ 最低 ¥219…               │
│          (弹性空白)        │
│ ┌──────────────┐ ┌────┐  │  底部按钮行，高 40dp
│ │ 🎙 语音下达   │ │ ⚡ │  │  主按钮：权重填满，渐变；次按钮：40×40 ghost
│ └──────────────┘ └────┘  │
└──────────────────────────┘
```
- **状态 Pill 文案与圆点颜色**：
  - `待命 · Neon`：`state.idle`
  - `执行中 · 02:14`：`state.run`；只在 Worker 推送时更新，不做逐秒刷新，避免耗电
  - `已完成`：`accent.neon`
  - `失败`：`state.err`
- **预览行**：有新报告时显示报告摘要第一行；待命且没有新报告时，显示 `text.3` 的「点 🎙 说一句就行」。
- **主按钮**：`bg_pill_primary`，左侧麦克风图标 16dp 着 `on.accent`，间距 6dp，文字「语音下达」Label 13sp SemiBold `on.accent`。
  - 点击：`actionStartActivity<QuickAskActivity>(mode=VOICE)`，打开后直接开始听写。
- **⚡ 次按钮**：`bg_pill_ghost`，图标 18dp 着 `accent.neon`。
  - 点击：`QuickAskActivity(mode=PRESET)`，打开后预设卡片区自动获得焦点。
- **↗ 及头部区域点击**：有未读报告时打开最新报告（`MainActivity` + `route=reports/latest`），否则打开指令台。
- **4×2 变体（250×110）**：左半部分沿用上面的布局；右半部分并排放 3 张预设迷你卡（emoji + 4 字标题，各 40dp 高），点击直接派发。

### 2.2 右上 2×2 · CodexBar 额度卡（改 `QuotaGlanceWidget.kt`）
现状问题：16dp 内边距、20dp 圆角，和左卡不一致；纵向堆叠"每个服务 × 每个窗口"，2×2 下必然被裁切；24 段进度条在 124dp 宽里每段只有约 4dp，看起来很碎。
新规则：用 `LocalSize.current` 判断尺寸，**宽 <200dp 走 `CompactLayout`**，其余尺寸保持现有布局（只把背景、圆角、内边距换成共享 token）。

```
┌──────────────────────────┐
│ 额度                 ⟳  │  头部 20dp："额度" Label 13sp text.1；⟳ 16dp 着 text.3，热区 32dp
│                          │  8dp
│ ● GPT            72%     │  标签行 22dp：圆点 6dp 着 accent.gpt + "GPT" Label 13sp Medium text.2；百分比 18sp SemiBold
│ ▰▰▰▰▰▰▰▰▰▰▰▱▱▱▱▱      │  4dp 后接 3dp 高、16 段、段间距 2dp、每段圆角 1.5dp
│ 5h 窗 · 2h 10m           │  3dp 后接 Micro 10sp text.3
│                          │  10dp
│ ● Gemini         88%     │  同上，accent.gemini
│ ▰▰▰▰▰▰▰▰▰▰▰▰▰▰▱▱      │
│ 周 · 5d 3h               │
└──────────────────────────┘
```
高度核算：20 + 8 + (22+4+3+3+12)×2 + 10 = 126dp，刚好在 124~132dp 的范围内。如果实测只有 124dp，把块间距从 10 压到 8。
- **每个服务只显示最紧张的那个窗口**：取 `labels` 里剩余比例最低的一个。窗口名缩写为 `5h 窗` / `周` / `日`，与倒计时同行，用「 · 」隔开。
- **颜色**：百分比文字和已填充段默认用该服务的品牌 accent（`accent.gpt` / `accent.gemini`）。剩余 <30% 时两者都换成 `state.run`，<15% 换成 `state.err`。未填充段用 `fill.ghost`。
  - 改动点：废弃现有 `utilizationColor` 的红/黄/绿三色；**也不要用 `service.brandColor`**（OpenAI 黑/Google 多色放在深梅紫底上会脏）。
- **服务选择**：只渲染 GPT 和 Gemini。用户勾选了 >2 个服务时，2×2 下只取前两个。
- **无数据**：百分比位显示 `—`，进度轨道全部用 `fill.ghost`，倒计时位显示「等待同步」。
- **刷新**：点击后图标立即切到 `accent.neon`（旋转动画 Glance 做不到，用变色表示"刷新中"），回调结束后 update 恢复原色。点击卡片其余区域打开 CodexBar 主页。

## 3. Part 2 — 氖喵管家 Compose App

只做暗色主题，不跟随系统切换。`MaterialTheme(colorScheme = darkColorScheme(...))` 只映射 surface/primary 等少量槽位，组件颜色直接用上面的 token。
依赖保持最少：Compose BOM + Material3 + Navigation + 一个 Markdown 渲染库（见 3.3）。

### 3.1 Quick-Ask 底部面板（`QuickAskActivity`）
**窗口设置**：
- 主题 `Theme.NeonButler.Overlay`：`windowIsTranslucent=true`、`windowBackground=@android:color/transparent`、`windowBlurBehindEnabled=true` + `windowBlurBehindRadius=24dp`（API 31+，HyperOS 支持）、`backgroundDimAmount=0.35`。
- Manifest：`taskAffinity=".quickask"`、`excludeFromRecents=true`、`launchMode=singleTask`、`windowSoftInputMode=adjustResize`。
- 这样从桌面点击只会弹出面板，**不会冷启动整个 App 再切页面**。Activity 只加载面板所需的模块，不初始化报告/规则页。

**进入/退出动效**：从底部 slide + fade，320ms `FastOutSlowIn`；点击遮罩或下滑超过 30% 时关闭，240ms。

**面板结构**（自上而下；`sheet.fill`，顶部圆角 28dp，水平内边距 16dp，高度随内容、最高 88% 屏高，加 `imePadding()`）：
1. **拖拽把手**：36×4dp，`#4DFFFFFF`，上边距 10dp。
2. **模型 Pill 行**（高 34dp，上边距 14dp，可横滑，间距 8dp）：
   - 选项：`Neon (默认)` · `氢基米 (快)` · `碳基米 (深)` · `Opus (规划)`。
   - 未选中：`fill.ghost` 底，`text.2` 字。
   - 选中：模型 accent 20% 透明度的底 + 1dp accent 描边 + accent 色字 + 外发光（`shadow(8dp, spotColor=accent@40%)`）。
   - 切换时 150ms 颜色过渡，配 `KEYBOARD_TAP` 触感。
3. **预设卡区**（上边距 14dp）：`LazyHorizontalGrid(rows=2)`，单卡 148×60dp，圆角 16dp，`surface.2` 底，间距 8dp。
   - 卡片内容：emoji 20sp + 标题 Label 13sp text.1，下面跟 Caption 11sp text.3 的模型名。
   - 点击——模板含 `{输入}`：把模板填进输入框并**选中 `{输入}` 这段文字**，弹出键盘，用户直接打字替换。
   - 点击——模板不含 `{输入}`：立即派发，底部弹出 3 秒「已派发 · 撤销」Snackbar，配 `CONFIRM` 触感。
4. **输入框**（上边距 14dp）：`surface.2` 底，圆角 16dp，内边距 14dp，最少 3 行、最多 8 行，Body 15sp。
   - 占位文字 `text.3`：「说点什么，或选上面的卡片」。
   - 听写中，未定稿的部分用 `text.3` 斜体实时显示。
5. **语音 + 发送栏**（高 72dp，上下边距 12dp）：
   - **左侧 48dp 模式切换**：「听写」（字母图标）/「录音」（波形图标）。两种模式的图标不同，切换后底下的提示条变成「转文字到输入框」或「原声发给 agy」，避免用户分不清自己在哪种模式。
   - **中间 64dp 圆形主键**：渐变底。
     - 听写模式：点一下开始/停止 `SpeechRecognizer`，转出的文字写入输入框。
     - 录音模式：**按住录音，松开结束；上滑 60dp 取消；左滑锁定后可以松手**。录音时主键外圈有 1.0~1.15 倍的呼吸缩放（800ms 循环）。
   - **右侧 48dp 发送键**：`accent.neon` 实心圆 + 深色箭头。输入为空且没有附件时降为 30% 透明度。
6. **录音波形**（录音时替换输入框上半部分）：24 根竖条，宽 3dp、间距 2dp、圆角，颜色从 `accent.neon` 线性渐变到 `accent.sakura`。每 60ms 采样一次 `maxAmplitude` 映射到 4~28dp 高度，用 `animateDpAsState(80ms)` 平滑。左侧显示计时 `0:12`（tnum）。
   - 录音结束后变成附件 Chip：`🎙 0:12 原声`，带播放/删除两个 24dp 图标，`surface.2` 底，圆角 12dp。
7. **派发按钮**：有内容时，发送键左侧会展开一个 Pill「锁屏后台交作业」，高 40dp，ghost 底 + accent.neon 字。
   - 点击后：触感 `CONFIRM` → 面板 240ms 下滑收起 → 系统 Toast「已交给 Neon，完成后通知你」。之后任务在后台继续执行，锁屏不影响。

### 3.2 完整 App 骨架
- **导航位置**：放在**底部浮动分段条**（为了左手拇指够得到，不放顶部）。高 56dp，水平内边距 16dp，距底 12dp + 导航栏 inset，`surface.1` 底，圆角 28dp，1dp `outline` 描边。
- **三个分段**：「指令台 / 报告匣 / 规则」。选中项背后有 `accent.neon` 16% 的滑块，280ms spring 跟随移动；文字 Label 13sp，选中用 `text.1`，未选中用 `text.3`。
- **页面背景**：`app.bg`，顶部叠一层径向光晕（`accent.neon` 8% → 0，半径 360dp，圆心在 (20%, 0)），呼应壁纸的柔光。

#### 指令台（Command Deck）
1. **页面标题**：「氖喵管家」Display 22sp，右侧放 32dp 头像位（Neon 图标）。
2. **状态卡**（`surface.1`，圆角 20dp，内边距 16dp）：
   - 一行两个健康指示：`● Agy Ultra` 和 `● VScreen`。圆点 8dp：正常 `state.idle`，异常 `state.err` 并做 1.2s 透明度呼吸。
   - **执行中**时，卡片下半部分展开一条运行横幅：左侧 3dp `state.run` 竖条，然后是任务名 Body 15sp + 已用时 `02:14`（tnum，text.2），右侧 36dp 圆形停止键（1dp `state.err` 描边 + 方块图标）。
   - 点停止会弹确认对话框，不直接停。
3. **预设卡网格**：`LazyVerticalGrid(columns=2)`，间距 12dp，单卡高 96dp，`surface.1` 底，圆角 20dp，内边距 14dp。
   - 卡片内容：左上 emoji 24sp，右上 16dp 编辑图标（text.3）；底部是标题 Title 15sp SemiBold 1 行 + 模型徽标（Caption 11sp，模型 accent 色字 + accent 15% 底，圆角 6dp）。
   - **点击**：与 3.1 的预设卡逻辑相同。**长按/点编辑图标**：打开编辑面板。
   - 按下反馈：卡片缩到 0.97 倍（100ms），松开回弹。
4. **新建卡**：「+ 新建指令卡」卡片尺寸与预设卡相同，1.5dp 虚线描边（`outline`，PathEffect 6/4），中间是 + 图标和 Label 13sp text.2。
5. **编辑面板**（BottomSheet，与 3.1 相同的面板样式），字段依次为：
   - emoji 选择：12 个常用 emoji 一行 + 自定义输入
   - 标题（≤8 字）
   - 默认模型（4 段 SegmentedButton）
   - Prompt 模板（多行，上方有「插入 {输入}」Chip）
   - 执行方式开关：「直接发 / 先填入」
   - 底部：删除（`state.err` 文字按钮）+ 保存（主按钮）
6. **底部输入栏**：与 3.1 的输入框和发送栏样式一致，吸附在分段条上方，默认折叠成单行。

#### 报告匣（Reports）
- 数据源：`/sdcard/Download/NeonReports/` 目录，按修改时间倒序。右上角有「清理 7 天前」文字按钮（text.2），点击后先确认，并显示将释放的条数。
- **列表卡**（`surface.1`，圆角 20dp，内边距 14dp，间距 10dp）：
  - 第 1 行：模型徽标 + 时间（Caption 11sp text.3，格式「今天 20:31」）
  - 第 2 行：标题 Title 15sp SemiBold，1 行
  - 第 3 行：摘要 Body 13sp text.2，1 行
  - 未读报告在左上角加 6dp `accent.neon` 圆点
- **删除**：左滑露出删除（`SwipeToDismissBox`，底色 `state.err` 20%），删除后底部给 4 秒撤销。
- **阅读器**：
  - 页面：`app.bg`，顶栏 56dp（返回 / 标题 / 删除），正文水平边距 18dp，Body 15sp，行高 1.6。
  - 渲染库：用 `mikepenz/multiplatform-markdown-renderer-m3`（支持表格、可自定义链接处理）。
  - 表格：表头 `surface.2` 底，单元格内边距 8×6dp，1dp `outline` 分隔线，宽表可横向滚动。
  - **深链**：`androidamap://` 和 `taobao://`（以及 `openapp.jdmobile://`、`pinduoduo://`）渲染成可点 Chip——高 32dp，`surface.2` 底，左侧 16dp 图标，accent 色文字「在高德打开」/「在淘宝打开」。点击走 `Intent.ACTION_VIEW`；目标 App 未安装时 Toast 提示，不崩溃。

#### 规则（Rules & AGENTS.md）
- **章节跳转**：顶部吸顶一行章节 Chip（解析 `## ` 标题生成，可横滑，高 32dp），点击后用 `animateScrollTo` 跳到对应章节。
- **编辑器**：`BasicTextField` 全屏，Body 14sp，行高 22sp，`surface.1` 底，圆角 20dp，内边距 16dp。用 `VisualTransformation` 做轻量高亮：`#`/`##` 标题行用 `accent.neon` SemiBold，`- ` 列表符号用 text.3，`` ` `` 代码用 `surface.2` 底。
- **底部操作栏**（位于分段条上方，高 56dp）：
  - 左侧「恢复备份」文字按钮：打开备份列表面板，带时间戳和大小，选中后需二次确认。
  - 右侧主按钮「保存并同步 GEMINI.md」：有未保存修改时，按钮右上角显示 6dp `accent.sakura` 圆点。
  - 保存成功：按钮内容 200ms 变成 ✓「已同步」，1.5 秒后恢复。
  - 保存失败：按钮抖动（±4dp，3 次）+ 错误 Snackbar。
- **离开保护**：有未保存修改时离开页面，弹出「保存 / 放弃 / 取消」三选一对话框。

## 4. 验收清单（Neon 实现后自查）
- [ ] 中间屏截图中两张卡左右并排时，圆角、描边、透明度、内边距、标题基线**像素级对齐**，从视觉上能看出是一套。
- [ ] 小组件宽高分别设为 110 / 124 / 160dp 三档时都不裁切，`2h 10m` 和 `5d 3h` 都能完整显示。
- [ ] 在壁纸最亮的区域（左上角天空），`text.3` 的倒计时仍然可读；如果读不清，把 `card.fill.top` 的透明度提到 `#B8`。
- [ ] 从点击 🎤 到面板出现并开始听写 ≤ 400ms（热启动），期间不出现 App 主界面。
- [ ] 全程没有终端、等宽黑白、`.sh` 字样；所有按钮触控热区 ≥ 40dp。
