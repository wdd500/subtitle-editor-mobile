# 字幕编辑器 Mobile（Subtitle Edit Mobile）

参照开源项目 [Subtitle Edit](https://github.com/SubtitleEdit/subtitleedit) 的**字幕浏览 / 查看 / 修改**核心功能，
全程由Qwen3-flash-next模型生成（使用strata项目 https://github.com/Niko1221/Strata ）AI全程生成，经多版修改，字幕查看功能基本完备，因为是自用，后期如果没有太严重问题不会再更新了。
希望对此功能有需要的朋友能有所帮助。

为 Android 手机重新设计的原生应用（Kotlin + Jetpack Compose + Media3 ExoPlayer）。

> 功能分析与桌面版 → 移动端的设计映射见 [docs/ANALYSIS.md](docs/ANALYSIS.md)。

---

## English

A native Android subtitle viewer/editor rebuilt from scratch for phones, modelled on the core
browse / view / edit features of the desktop open-source project
[Subtitle Edit](https://github.com/SubtitleEdit/subtitleedit). Written in Kotlin with
Jetpack Compose for the UI and Media3 ExoPlayer for playback.

**What it does**

- **Opens subtitles** through the Storage Access Framework; auto-detects **SRT / WebVTT / ASS(SSA) / SubViewer1**
  and the text encoding (UTF-8 with or without BOM, GB18030). Can also be launched from a file manager's
  “Open with” menu.
- **Reads along with the video**: a cue list (index / text / start → end / duration) whose current line is
  highlighted and auto-scrolled; subtitles are also drawn on top of the video picture, honouring ASS
  alignment overrides such as `{\an8}`.
- **Edits**: text with B/I/U tags around the selection, character and line counts, start/end time fields,
  duration readout, **±1 s / ±1 frame nudging**, “start/end = current playback position”, 60-step undo/redo.
- **Structure**: insert, append, delete, duplicate a line, merge with the previous/next cue, split at the caret.
- **Batch tools**: time shift (all cues or from the selected one, in h/m/s/ms), find & replace
  (case-sensitive option, replacement count), uppercase/lowercase/sentence case, and “fix common errors”
  (overlaps, too-short cues, sorting).
- **Saves** in place, or Save As with a chosen format; warns about unsaved changes.
- **Phone-first layout**: portrait splits video above the list, landscape/tablet puts them side by side;
  bottom sheet editor; a FAB creates a cue at the current playback position; light/dark/system theme;
  adjustable font size for the list and the overlay.
- **Favourite folders (new in 1.8)**: keep up to 12 folders, then tap one and the app lists the folder itself
  and opens the file itself — the system file picker is not involved at all, so the behaviour is identical on
  every device. This replaces the old “remember the last browsed folder”, which vendor skins
  (Xiaomi / HyperOS in particular) were observed to ignore.
- **Recent files that keep working**: opening a recent entry probes the saved URI first; if it can no longer be
  read, the same file is recovered under an authorised favourite folder and the record is repaired.

**Prebuilt APKs** — see [Releases](../../releases). `*-release.apk` is signed and minified (recommended for
daily use), `*-debug.apk` keeps logs, and `*-release-unsigned.apk` cannot be installed and is published only
so the build output is reproducible for audit.

**Build** — JDK 17+, Android SDK platform 34, no Android Studio needed:

```bash
./gradlew :app:assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:testDebugUnitTest    # 67 pure-JVM unit tests
```

**License / copyright** — see [License](#license--版权) at the end of this file: parts derived from the upstream
Subtitle Edit project stay under **GPL-3.0-or-later**, everything else is **MIT**.

---

## 截图 Screenshots

| 首页 · 常用文件夹 | 点卡片后应用自己列目录 | 编辑器 |
|---|---|---|
| ![home favourites](docs/screenshots/home_favorites.png) | ![folder browse](docs/screenshots/home_favorites_browse.png) | ![editor](docs/screenshots/editor.png) |


## 功能一览

| 功能 | 说明 |
|---|---|
| 打开字幕 | SAF 选择文件；自动识别 **SRT / WebVTT / ASS(SSA) / SubViewer1**；UTF-8/GB18030 编码自动探测；也可从系统文件管理器“打开方式”直接调起 |
| 查看 | 字幕列表（序号/文本/开始→结束/时长），播放时**当前行高亮 + 自动滚动跟随**；视频画面上叠加渲染字幕（含 ASS `{\an8}` 等对齐覆盖） |
| 列显示设置 | 列表工具条（铅笔右侧的“显示列”图标）或 **设置 → 字幕列表显示列** 中可逐条开关 **行号 / 开始时间 / 结束时间 / 时长**；选择即时生效并持久保存。窄屏下时间行用 FlowRow 自动换行，不会被裁剪；全部关闭时间列即进入“只看文本”模式。另有 **在视频画面上叠加显示字幕** 开关（顶栏菜单也可切换） |
| 对照视频 | Media3 ExoPlayer 播放视频，进度轮询驱动字幕同步；无视频时可拖动“虚拟时间轴”逐条查看 |
| 修改 | 文本编辑（B/I/U 标签包裹选区、字数/行数统计）、开始/结束时间输入、时长显示、**±1s / ±1帧微调**、起点/终点=播放位置、撤销/重做（60 步快照） |
| 结构调整 | 插入 / 追加 / 删除 / 复制一行 / 与上下一条合并 / 从光标处拆分 |
| 批量工具 | 平移时间（全部或从选中行起，时/分/秒/毫秒）、查找与替换（区分大小写、全部替换计数）、全部大写/小写/句首大写、修复常见错误（重叠、超短时长、排序） |
| 保存 | 原地保存；另存为（可选目标格式，SAF 保存对话框）；未保存修改关闭时提醒 |
| 手机适配 | 竖屏上下分栏（视频在上、列表在下）；横屏/平板左右分栏；底部弹层编辑器；FAB 在播放位置一键新建字幕；浅色/深色/跟随系统主题；列表与叠加字号可调 |
| 最近文件 | 首页显示最近打开（含 SAF 持久化授权），一键继续编辑。点历史条目走 `openRecent`：先探一次地址还能不能读，读不动就**从已授权的常用文件夹里把同一个文件找回来**并换掉旧地址，仍失败才给一条可操作的说明——不会像以前那样点了没反应 |
| 常用文件夹 | 收藏放字幕的目录（最多 12 个）。点了**由应用自己列目录、自己打开文件**：目录带长期授权，一点就直达该目录里的字幕/视频，**不经过系统文件选择器**，所以任何机型行为都一致。首页卡片可进入、可移除；编辑器溢出菜单「添加到常用文件夹…」把当前文件所在目录收藏起来；设置里列出全部收藏并可清除（同时收回授权）。**这一条取代了旧版「记住最后浏览的文件夹」**——起始位置只是给系统选择器的建议，小米/澎湃这类实测会忽略，我们控制不了，1.8 起不再尝试 |
| 首页入口 | 首页顶栏有**设置**图标，正文下方并排 **设置 / 关于** 两个按钮——不必先进编辑器即可调整字号、主题、列显示等，或直接查看版本与许可信息（与编辑器菜单里的是同一套对话框） |

## 构建

环境要求（已在如下环境验证通过）：

- JDK 17+（本项目使用 Temurin 25）
- Android SDK Platform **android-34**、build-tools 34.0.0
- 无需 Android Studio —— 直接用 Gradle wrapper：

```powershell
# Windows
.\gradlew.bat :app:assembleDebug        # 产物: app/build/outputs/apk/debug/app-debug.apk
.\gradlew.bat :app:testDebugUnitTest    # 运行 core 层单元测试
```

`local.properties` 中的 `sdk.dir` 请指向本机的 Android SDK 路径。

> 版本说明：AGP 8.13.2 依赖的 Gradle 内部 API 在 **Gradle 9.6 起被移除**，
> 因此本项目锁定 wrapper 为 **Gradle 9.5.1**；Compose BOM 选用与 compileSdk 34
> 兼容的 2024.12.01；Media3 使用 1.3.1（更高版本要求 compileSdk 35+）。

## 目录结构

```
app/src/main/java/com/subtitleedit/mobile/
├── core/          # 纯 Kotlin 字幕引擎（无 Android 依赖，可单元测试）
│   ├── TimeCode.kt        # 时间码：多格式解析/输出
│   ├── Paragraph.kt       # 单条字幕（序号/起止/文本）
│   ├── Subtitle.kt        # 文档：二分查找当前行、排序、修错
│   ├── SubtitleFormat.kt  # 格式接口 + 注册表 + 自动嗅探
│   ├── SrtFormat / WebVttFormat / AssFormat / SubViewerFormat
│   ├── SubtitleTextCodec.kt  # BOM/UTF-8/GB18030 解码
│   ├── TextFormatting.kt  # 标记剥离、预览、大小写转换
│   ├── EditOps.kt         # 插入/删除/复制/合并/拆分/平移/替换…
│   ├── FavoriteMemory.kt  # 常用文件夹：编解码/上限 + URI 与文档 id 纯字符串解析
│   ├── RecentMemory.kt    # 最近打开条目编解码
│   └── HistoryStack.kt    # 快照式撤销/重做
├── data/          # Prefs（偏好+最近文件+常用文件夹）、SubtitleFileRepo（SAF 读写、列目录、旧地址找回）、
│                   # Saf.kt（选择器 Intent 构造）
├── vm/            # EditorViewModel：文档/播放状态 + 全部编辑命令 + 收藏与历史找回
└── ui/            # Compose：Home / Editor（响应式分栏）/ 播放区 / 列表 /
                   # 编辑弹层 / 平移·查找替换·另存为·设置对话框
```

## 与桌面版的使用差异（手机端约定）

- 编辑一行采用**底部弹层**：关闭弹层即自动提交该行的文本与时间（等价于桌面版回车提交）。
- 结构性操作（合并/拆分/复制）会先提交当前草稿再执行，可在顶栏撤销。
- “按帧微调”的帧率可在设置中修改（默认 25fps）。
- 保存统一输出 **UTF-8（无 BOM）**。
- **常用文件夹（1.8 起取代“记住最后浏览的文件夹”）**：首页「常用文件夹」→「添加」选一个放字幕的目录，或编辑器溢出菜单「添加到常用文件夹…」收藏当前文件所在目录。之后点这张卡片，**应用自己列目录内容、自己打开文件**（`SubtitleFileRepo.listFolder` + `uriInTree`，目录带可持久化授权），完全不调用系统文件选择器——所以一点就直达，小米/澎湃这类 ROM 也没有可忽略的余地。目录内可继续进入子目录（「上一级」返回），列表只显示字幕与音视频文件并标出大小。
  旧版靠 `EXTRA_INITIAL_URI` 给系统选择器建议起始位置，**是否停靠完全由各家 ROM 自带的选择器决定**（实测小米 Civi 5 Pro / 澎湃 OS 直接忽略），我们既控制不了也无法验证，1.8 起把这条路线连同三种写法一并删掉（`Prefs` 里遗留的 `last_folder` / `seed_form` 会在启动时清除）。
- **打不开的历史记录会自动找回**：点首页历史条目先 `canAccess()` 探一次；读不动就 `recoverUri()`——把它挂到已授权的常用文件夹下重新拼地址（老版本 `file:///storage/emulated/0/…` 这类绝对路径也先换成文档 id 再试），成功则替换历史记录并提示「已重新连上这个文件」；确实找不回来才给一条照着做就能补救的说明。

## 版本记录

- **1.8（build 11）**：**新增「常用文件夹」快速访问，并移除已无法改善的「记住最后浏览的文件夹」**（小米 Civi 5 Pro / 澎湃 OS 实测三种写法都不认起始位置，这条路线到此为止）。`core/FavoriteMemory.kt` 是纯字符串的数据层（编解码、去重与 12 条上限、tree/document URI 解析、绝对路径→文档 id、找文件时选最深的收藏目录）；`data/SubtitleFileRepo.kt` 增加 `listFolder / uriInTree / treeDocumentId / treeDisplayName / releaseTreePermission / canAccess / recoverUri`；`ui/FolderBrowse.kt` 是应用自绘的目录浏览弹层（面包屑、上一级、只显示可打开的字幕与音视频、标大小）。收藏即申请**可持久化**读授权，取消收藏且无别的收藏指向同一目录时才收回。首页历史条目改走 `EditorViewModel.openRecent()`：先探地址，读不动就从收藏目录里找回同一个文件并替换旧地址——修掉「点击历史字幕记录不会打开字幕」。顺带修掉两处资源问题：`res/values/strings.xml` 全部中文此前是双重编码的乱码（应用内文案显示为「瀛楀箷…」，XML 里还混进了一行 `C:\Users\AI`），已重写为正确的 UTF-8；`SubtitleFileRepo.kt`、`Dialogs.kt` 中的中文注释与字符串同样损坏（含被吞掉的引号导致的语法错误），已修复。新增 `FavoriteMemoryTest` 20 项，删除 `LastFolderSeedTest`，单元测试共 **67 项**。
- **1.7（build 9）**：**起始位置写法可在设置里切**（针对小米 Civi 5 Pro 等 ROM 上“记住文件夹”不生效的反馈）。`Prefs.seedForm` 保存「文档写法 / 文件夹写法 / 已授权目录」三种之一，`Saf.seedFor()` 按写法把同一个文件夹换成 document / tree / 已持久授权目录的 URI，三个入口（OPEN_DOCUMENT / OPEN_DOCUMENT_TREE / CREATE_DOCUMENT）统一生效；设置面板显示「本机生效写法」与「设备与选择器」诊断行（`Build.BRAND/MODEL/RELEASE` + 解析到的选择器包名）。**不按品牌自动选写法**：这台模拟器的镜像 brand 就是 REDMI，猜不可靠，只做提示。同时修掉两处记录错误：① 自动配对的媒体/字幕不再覆盖「最后一次浏览的文件夹」（实测会把 `Pictures/7 - UVs` 退成 `Pictures`）；② tree URI 现在记**文件的父目录**而不是文件本身（`Saf.folderDocIdForTree`）。打开与另存为额外请求可持久化读写授权，让「最近打开 / 继续上次」在重启、重装后仍可用（对忽略起始位置的 ROM 是可用的替代路线）。新增日志标签 `SEED_FOLDER`。单元测试共 **62 项**（`LastFolderSeedTest` 15 项）。
- **1.6（build 7）**：**点击「打开字幕文件」时打开最后一次浏览的文件夹**。首页与编辑器的全部文件入口（打开/更换字幕、打开/更换视频、另存为、授权所在文件夹）都从上一次成功打开的文件所在目录开始：`data/Saf.kt` 由文档 id 反推父目录（`primary:Download/vfy16/verify16.srt` → `primary:Download/vfy16`）并存入 `Prefs.lastFolderUri`，再以 **document URI** 形式通过 `EXTRA_INITIAL_URI` 交给系统选择器（tree URI 会被 Android 14 的选择器忽略）。新增 `LastFolderSeedTest`（5 项，含含空格目录、SD 卡卷、MediaStore 无目录层级 id），单元测试共 **52 项**。
- **1.5（build 6）**：字号两行的数值框与 **－ / ＋** 按钮改为与「主题」筛选芯片同高（Material3 FilterChip 32dp）、同为胶囊描边；数值框改用自绘输入框以压到该高度（`OutlinedTextField` 最低 56dp 无法匹配）。
- **1.4（build 5）**：设置中「列表字号 / 视频字幕叠加字号」两行重排——数值框与左右 **－ / ＋** 按钮**等高对齐**，并删掉右侧“可直接输入数值，或按 －/＋ 以 1 步进（…）”说明文字（范围仍会静默钳制）。
- **1.3（build 4）**：首页新增设置/关于入口；**移除语音转文字功能**（相关代码、权限、入口全部删除）；修复打开 ASS 字幕播放时因对齐解析崩溃的问题；关于页写明编写方式与许可（上游 Subtitle Edit 代码沿用 GPL-3.0，其余代码 MIT）。
- **1.2**：视频与字幕自动配对（需授权所在文件夹）、阅读位置记忆。
- **1.1**：列显示设置、叠加字幕开关、行高自适应。

## 测试

`app/src/test/java/.../CoreFormatsTest.kt` 覆盖：SRT/VTT/ASS/SubViewer 解析与往返、
容错解析（无序号、`-->` 变体、短格式）、合并/拆分/平移、撤销重做、批量替换计数。

## License / 版权

**English**

- Where this project reuses logic from the upstream open-source project
  [Subtitle Edit](https://github.com/SubtitleEdit/subtitleedit) — format parsing rules, common
  error-fixing heuristics and the like — the upstream license applies: **GPL-3.0-or-later**. If that portion is
  redistributed, it must be offered under GPL-3.0 with corresponding source, as the upstream
  [LICENSE](https://github.com/SubtitleEdit/subtitleedit/blob/master/LICENSE) requires.
- All other code in this repository is released under the **MIT License**:
  Copyright © 2026 字幕编辑器 Mobile authors. See [LICENSE](LICENSE).
- Third-party libraries keep their own licenses: AndroidX / Material 3 / Compose / Media3 under
  Apache License 2.0, JUnit under EPL 1.0.
- **How this project was written**: the feature set was analysed from the upstream Subtitle Edit project with
  an AI model (Qwen3.8-Flash-Next), and the application code was written by AI throughout, under human
  direction and testing on an Android 14 emulator and physical devices.
- Trademarks belong to their owners; this is not an official Subtitle Edit product and is not affiliated with it.

**中文**

- 本项目若采用上游开源项目 [Subtitle Edit](https://github.com/SubtitleEdit/subtitleedit) 的代码或逻辑
  （字幕格式解析规则、常用错误修复逻辑等），沿用原项目许可 **GPL-3.0-or-later**；该部分若再分发，
  必须按上游 [LICENSE](https://github.com/SubtitleEdit/subtitleedit/blob/master/LICENSE) 的要求同时以 GPL-3.0 提供源代码。
- 本仓库其余代码采用 **MIT License**：Copyright © 2026 字幕编辑器 Mobile 作者。全文见 [LICENSE](LICENSE)。
- 第三方库各自保留原有许可：AndroidX / Material 3 / Compose / Media3 为 Apache License 2.0，JUnit 为 EPL 1.0。
- **编写方式**：功能集由 AI 模型（Qwen3.8-Flash-Next）分析上游 Subtitle Edit 项目得到，应用代码全程由 AI 编写，
  并在 Android 14 模拟器与真机上由人负责方向、验收与测试。
- 相关商标归各自所有者；本项目不是 Subtitle Edit 官方产品，与其无隶属关系。

**发布产物说明 / About the published binaries**

- `app-release.apk`：已签名（自签名密钥 `CN=Subtitle Editor Mobile`，仅存于发布者本机，未入库）、已开启 R8 混淆与资源压缩。
- `app-release-unsigned.apk`：未签名产物，不能安装，仅为让构建结果可核对而一并发布。
- `app-debug.apk`：debug 签名，保留日志，便于排查问题。
- 签名密钥库 `subtitle-release.jks` 与口令文件 `keystore.properties` **不在版本库里**（见 `.gitignore`）；
  自行构建时请生成自己的密钥，或移除 `signingConfigs` 中的 `releaseLocal` 配置。

