# 氖喵管家 (NeonButler)

轻量原生 Android 桌面 AI 管家外壳与前摄挖孔灵动消息岛，专为免 Root 手机本地 **Termux + Antigravity CLI (`agy`) + Agent-VScreen（息屏后台虚拟副屏）** 工作流打造。

告别简陋的命令行弹窗与通知栏长文轰炸：在手机桌面直接语音或点选卡片派单、锁屏后台操作 App，结果在**前摄挖孔周边的双层灵动胶囊横向滚动播报**，并同步写入桌面 **`4×2` 可上下滑动的简易回执窗口**。

---

## 实机效果预览（澎湃 OS 3 · 免解锁免 Root）

### 1. 桌面 `4×2` 双栏控制台 & 原生上下滑动回执窗
左栏提供无计时器的原生旋转状态胶囊与明文双入口（**语音下达** / **指令与提问**）；右栏内嵌可直接在桌面上**手指上下滑动翻阅**的完整回执窗口，执行期展示四段流光脉冲动效：

| 完成态 · 右侧可滑动简易回执窗 | 执行态 · 原生旋转光环 + 四段流光脉冲 |
| :---: | :---: |
| ![4x2 桌面回执卡](docs/images/01-widget-4x2-receipt.png) | ![执行期动效](docs/images/02-widget-running-pulse.png) |

### 2. 前摄挖孔灵动消息岛（`NeonIslandOverlay`）
任务运行期紧贴前摄挖孔两侧浮出微型黑曜计时胶囊（不遮挡左上时钟与右上信号电量）；出结果 `<1s` 内双层展开并在镜头底边下方无遮挡横向滚动播报核心结论，停留约 8 秒自动收回并停掉后台服务（平时零常驻耗电）：

| 运行态 · 挖孔两侧紧凑读秒 | 完成态 · 双层避让镜头滚动播报 |
| :---: | :---: |
| ![挖孔运行态](docs/images/03-island-running.png) | ![挖孔滚动回执](docs/images/04-island-reply-marquee.png) |

### 3. `24dp` 实时模糊速问面板 & 回执追问浮窗
点桌面卡片或灵动消息岛均在 **`~74ms`** 内直接于当前画面上方滑出 `24dp` 背景模糊浮层（不冷启全屏 App、不进最近任务）：
- 默认 **`氢基米 (Hydrogen)` + `Low · 秒回`**，一键切换 `Neon / 碳基米 / Opus` 与 **`Low / Med / High / Max` 4 档思考深度**；
- 支持 **系统实时听写转字** 与 **按住录原声直发 `agy`** 双语音模式；
- 查看回执时支持一键拉起高德/淘宝/京东/拼多多深链，或在底栏顺手追问下一句。

| 桌面模糊速问浮层（模型 + 4 档思考深度 + 双语音） | 模糊回执速览与顺手追问浮窗 |
| :---: | :---: |
| ![速问浮层](docs/images/06-quickask-sheet.png) | ![回执浮窗](docs/images/07-receipt-overlay.png) |

### 4. 配套 `4×1` 主屏双池额度横条（`CodexBar` 定制适配）
同色系半透明深梅紫 `4×1` 横条组件（放主屏天气正下方），同框监控 **GPT (Codex OAuth `wham/usage`)** 与 **Gemini (Termux `agy usage --json`)** 剩余额度百分比及重置倒计时：

<p align="center">
  <img src="docs/images/05-codexbar-4x1-bar.png" width="76%" alt="CodexBar 4x1 横条额度卡" />
</p>

### 5. 完整 App（指令台 · 报告匣 · 在线编辑 `AGENTS.md`）
内置浮动底栏三页：实时检测 `Agy Ultra` 与 `VScreen (127.0.0.1:18765)` 双绿灯状态、可视化新建/编辑常用指令卡（支持 `{输入}` 占位自动选中）、原生暗色 Markdown 报告阅读器，以及带章节速跳和备份恢复的 `AGENTS.md` / `GEMINI.md` 同步编辑器：

| 指令台（健康监测 + 可视化指令卡管理） | 规则页（在线编辑同步 `AGENTS.md`） |
| :---: | :---: |
| ![指令台](docs/images/08-app-command-deck.png) | ![规则编辑](docs/images/09-app-rules-editor.png) |

---

## 目录结构

- `app/` — `NeonButler` 原生 Android 工程源码（Kotlin · Jetpack Compose · Jetpack Glance 1.1 · `WindowManager` 挖孔灵动岛）
- `termux-scripts/` — 手机 Termux 侧配套调度脚本（`neon_runner.py`、`dump_agy_quota.sh`、`sync_rules.sh`、`stop_neon.sh`、`check_health.sh`、`AGENTS.example.md`）
- `companion-codexbar-4x1/` — 基于 [hyunnnchoi/CodexBar-android](https://github.com/hyunnnchoi/CodexBar-android)（源自 [steipete/CodexBar](https://github.com/steipete/CodexBar)，MIT）适配的 `4×1` 横条布局与 Termux `agy usage --json` 免抢号桥接补丁
- `docs/ui_design_spec.md` — 完整视觉 Token 与交互规格文档

---

## 编译与部署要点

1. **手机前置底座**（免 Root）：
   - 安装 `Termux`（在 `~/.termux/termux.properties` 开启 `allow-external-apps = true`）、`Shizuku`、`Agent-VScreen`（本机 `127.0.0.1:18765`），并在 Termux 内完成 `Antigravity CLI (agy >= 1.5.22)` OAuth 登录；
   - 将 `termux-scripts/` 部署至 Termux `~/neon-agent/` 并赋予执行权限（`chmod +x *.py *.sh`）。
2. **编译安装 `NeonButler`**：
   ```bash
   ./gradlew assembleDebug
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```
3. **一次性授予跨沙盒调度与澎湃 OS 保活权限**：
   ```bash
   adb shell pm grant com.neon.butler com.termux.permission.RUN_COMMAND
   adb shell pm grant com.neon.butler android.permission.RECORD_AUDIO
   adb shell pm grant com.neon.butler android.permission.POST_NOTIFICATIONS
   adb shell appops set com.neon.butler SYSTEM_ALERT_WINDOW allow
   adb shell appops set com.neon.butler MANAGE_EXTERNAL_STORAGE allow
   # Xiaomi HyperOS 自启动 / 后台弹出界面 / 省电无限制白名单
   adb shell appops set com.neon.butler 10008 allow
   adb shell appops set com.neon.butler 10021 allow
   adb shell dumpsys deviceidle whitelist +com.neon.butler
   ```

---

## License

[MIT](LICENSE)（其中 `companion-codexbar-4x1/` 衍生自 MIT 协议开源项目 [hyunnnchoi/CodexBar-android](https://github.com/hyunnnchoi/CodexBar-android) 与 [steipete/CodexBar](https://github.com/steipete/CodexBar)）。
