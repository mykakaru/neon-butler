# 氖喵管家 (NeonButler) v3.2

手机桌面直接提问，前摄胶囊显示执行阶段，完成后在 4×2 卡片里上下滑动阅读。点开回执后，上拉把手展开全文，下拉回到半屏。正文支持选词复制，代码块可以换行或整段复制，报错时可打开脱敏日志。

## 六个模型与两条执行通道

| 模型 | 快捷前缀 | 通道 | 可选档位 |
| --- | --- | --- | --- |
| 氢喵、氖喵 | `/h`、`/n` | Termux agy | Low、Medium、High、Extra |
| 碳喵、Opus | `/c`、`/o` | Termux agy | Low、Medium、High |
| 6.3Astra、6.2Sol | `/63` 或 `/a`、`/62` 或 `/s` | Codex OAuth Responses | Low、Medium、High、Extra、Max |

模型名后加空格和问题即可使用快捷前缀。切换模型会临时限制档位，切回时恢复手选值。GPT 支持联网检索、Termux 命令和本地图片读取。原声直录交给 GPT 时先由 agy 转写，需要该通道可用。

任务每 2.5 秒更新一次心跳。超过 25 秒没有新心跳或派发 30 秒仍未启动时，App 提示中断；系统冻结 Termux 时可点运行通知里的唤醒按钮。地区限制、账号权限和设备省电策略仍会影响执行。健康灯反映本机配置和服务状态，不代表远端一定接受请求。

**隐私与权限**　仅在个人可信设备上使用。模型可以在 Termux 用户权限下执行命令，命令执行没有独立沙箱。请只派发可信指令。报告与脱敏日志会保存在共享下载目录，仍可能包含问题、工具输出和位置等个人信息，请勿直接公开。不要将账号文件、设备配置或原始日志提交到仓库。

---

## 实机效果预览（澎湃 OS 3 · 免解锁免 Root）

### 1. 桌面 `4×2` 双栏控制台 & 原生上下滑动回执窗
左栏提供无计时器的原生旋转状态胶囊与明文双入口（**语音下达** / **指令与提问**）；右栏内嵌可直接在桌面上**手指上下滑动翻阅**的完整回执窗口，执行时，只有顶部的流光条每 180 毫秒切换一帧。下方的阶段、计时和任务标题保持原位。

| 完成态 · 右侧可滑动简易回执窗 | 执行态 · 原生旋转光环 + 八帧流光 |
| :---: | :---: |
| ![4x2 桌面回执卡](docs/images/01-widget-4x2-receipt.png) | ![执行期动效](docs/images/02-widget-running-pulse.png) |

[查看八帧流光连拍](docs/images/09-widget-comet-8.png)

### 2. 前摄挖孔灵动消息岛（`NeonIslandOverlay`）

执行时，胶囊以屏幕顶部的前摄为中心。左侧显示模型缩写，右侧先显示两个字的阶段提示，再切换为计时。收到回复后，胶囊向下展开，在状态栏下方横向滚动摘要。点卡片打开回执，上滑收起。无人操作约 8.5 秒后，卡片自动收回并结束监控服务。

| 运行态 · 挖孔两侧紧凑读秒 | 完成态 · 双层避让镜头滚动播报 |
| :---: | :---: |
| ![挖孔运行态](docs/images/03-island-running.png) | ![挖孔滚动回执](docs/images/04-island-reply-marquee.png) |

### 3. 速问面板和回执抽屉

指令台底部可直接唤起文字或语音输入。键盘弹出时，常用指令收成一排。上拉把手展开面板，输入框随之增高。文字模式可以切换输入法。内置听写与原声直录支持轻点切换和按住说话，结束前保留 300 毫秒尾音。

| 桌面模糊速问浮层（六模型 + 动态档位 + 双语音） | 模糊回执速览与顺手追问浮窗 |
| :---: | :---: |
| ![速问浮层](docs/images/06-quickask-sheet.png) | ![回执浮窗](docs/images/07-receipt-overlay.png) |

### 4. CodexBar 4×1 三池额度横条

GPT 读取 Codex 额度。启用 Termux 桥接后，Gemini 和 Claude 共享一次 `agy usage --json` 的结果，15 秒内复用。Claude 优先采用已配置的独立凭据，否则读取 `Claude and GPT models` 组。旧双池组件首次更新时自动补入第三列，保留原组件 ID。

<p align="center">
  <img src="docs/images/05-codexbar-4x1-bar.png" width="76%" alt="CodexBar 4x1 横条额度卡" />
</p>

### 5. 完整 App（指令台 · 报告匣 · 在线编辑 `AGENTS.md`）
指令台显示 Agy、GPT、VScreen 三个健康灯。报告匣可回看历史结果，规则页管理个人执行说明。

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

配套目录提供 CodexBar-android 的差异文件，按目录覆盖至对应上游源码。请在各自原目录用相同签名编译并覆盖安装，以保留桌面组件。配套代码不包含个人账号导入逻辑。

1. **手机前置底座**（免 Root）：
   - 安装 `Termux`（在 `~/.termux/termux.properties` 开启 `allow-external-apps = true`）、`Shizuku`、`Agent-VScreen`（本机 `127.0.0.1:18765`），并在 Termux 内完成 `Antigravity CLI (agy >= 1.5.22)` OAuth 登录；
   - 安装 Python 3、coreutils 和 util-linux。GPT 通道需要 Termux 里已有个人 Codex OAuth 登录文件 `~/.codex/auth.json`，仅限本人读写。将示例规则另存为 `~/neon-agent/AGENTS.md`。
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
