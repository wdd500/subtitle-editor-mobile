# Subtitle Edit 字幕浏览/查看/修改功能分析 与 移动端复刻设计

分析对象：<https://github.com/SubtitleEdit/subtitleedit>（Nikse/Subtitle-Edit，C#/.NET WinForms 桌面应用）。
本文档说明其“浏览 → 查看 → 修改”主链路的实现方式，以及本项目在 Android/Compose 上的对应设计。

## 1. 桌面版核心结构（与本功能相关的部分）

| 桌面版组件 | 职责 |
|---|---|
| `libse/Core/Subtitle.cs` | 字幕文档对象：`Paragraph` 列表、二分查找当前行、排序、合并/拆分、时长修复（`FixCommonErrors` 调用入口）、格式互转 |
| `libse/Core/Paragraph.cs` | 一条字幕：序号 + 开始/结束 `TimeCode` + 文本；`GetText`/字符数统计（忽略内联标记） |
| `libse/Core/TimeCode.cs` | 时间码：毫秒存储，多格式解析与输出（`HH:MM:SS,mmm` 等） |
| `libse/Forms/...Format`（数百个） | 每种字幕格式一个 `SubtitleFormat` 子类：`Parse`/`Generate` 两向转换 |
| `SubtitleForm.cs`（主窗体） | 文件打开/保存、播放同步、编辑命令、撤销栈 |
| 主列表 `ListView` | 五列：序号 / 开始 / 结束 / 时长 / 文本；双击进入编辑；“自动滚动到当前行”选项 |
| 底部编辑区 | 富文本框（`<i>/<b>/<u>` 工具条按钮包裹选区）、开始/结束/时长编辑、**±1s/±1 帧**步进按钮、“显示视频位置作为开始/结束时间”、单行操作（删除/复制/合并/拆分） |
| 视频区 | 通过 mpv/VLC/ActiveMovie 播放，播放位置回调驱动列表高亮与叠加显示 |
| 同步/工具菜单 | Adjust time（平移全部或选中之后）、查找替换、大小写转换、Fix common errors、历史撤销/重做 |

关键行为特征（复刻时保留）：

1. **列表与播放器双向联动**：播放位置 → 高亮当前行 + 自动滚动；点击行 → 视频 seek 到该行开始。
2. **编辑以“行”为单位即时提交**，每次提交进入撤销栈（快照式）。
3. **时间编辑三态联动**：改开始时间（可选保持时长联动结束时间）、改结束时间、按时长增减；步进支持 1 秒与 1 帧。
4. **格式与编码分离**：打开时按扩展名 + 内容嗅探格式，按 BOM/启发式探测文本编码；另存为可随时换格式。
5. **批量修正**：重叠/负时长/超短时长等“常见错误”一次性修复。

## 2. 移动端复刻映射

| 桌面版 | 本项目（`com.subtitleedit.mobile`） |
|---|---|
| `Subtitle/Paragraph/TimeCode` | `core/TimeCode.kt`、`core/Paragraph.kt`、`core/Subtitle.kt`（纯 Kotlin，无 Android 依赖，单测覆盖） |
| 数百个 Format 类 | `SubtitleFormat` 接口 + 4 种常用实现：`SrtFormat`、`WebVttFormat`、`AssFormat`、`SubViewerFormat`；`SubtitleFormats.detect` 保留“扩展名 + 内容嗅探” |
| Ude 编码探测 | `SubtitleTextCodec`：BOM → 严格 UTF-8 → GB18030 兜底（中文场景常见） |
| 主列表 ListView | `ui/CueList.kt`：LazyColumn 行卡（序号/预览/起止/时长），当前行高亮、选中行描边、单击 seek、点击/长按进入编辑 |
| 底部编辑区 | `ui/CueEditorSheet.kt` 底部弹层：文本框 + B/I/U、开始/结束时间输入、时长显示、±1s/±1f、起点/终点=播放位置、复制/合并/拆分/删除、上下行导航 |
| 播放器 + 位置回调 | `ui/VideoSection.kt`：Media3 ExoPlayer + 150ms 轮询 → `EditorViewModel.onPlayerPosition`；无视频时提供虚拟时间轴 Slider |
| 字幕叠加显示 | `SubtitleOverlay`：白字黑影叠加，ASS `{\an1..9}` 映射为 9 宫格位置 |
| SubtitleForm 命令 | `vm/EditorViewModel.kt`：全部编辑命令，先 `HistoryStack.snapshotBeforeChange` 再改，失败 `rollback` |
| Adjust time 对话框 | `ShiftTimesDialog`（全部 / 从选中行起；时/分/秒/毫秒 + 快捷量） |
| 查找替换 | `SearchReplaceDialog`（找下一个并滚动定位、单处替换、全部替换 + 计数提示） |
| Fix common errors | `Subtitle.fixCommonErrors()`：排序、重叠裁剪、超短时长补足 |
| 撤销/重做 | `HistoryStack`（60 步快照）+ 顶栏按钮 |
| 另存为（选格式） | `SaveAsDialog` + SAF `CreateDocument` |
| 选项对话框 | `SettingsDialog`：列表/叠加字号、主题（跟随/浅/深）、自动滚动、帧率、保持时长 |

## 3. 移动端适配的重新设计

桌面鼠标+键盘交互 → 触摸优先的重排：

- **响应式分栏**：`BoxWithConstraints` 在 720dp 断点切换——竖屏“视频在上、列表在下”，横屏/平板左右并排；不依赖旋转锁定（`configChanges` 自行处理，播放不中断）。
- **底部弹层代替常驻编辑区**：手机上列表占满屏，编辑一行时弹层覆盖下半屏，关闭即提交（对应桌面“回车提交行”的心智模型）。
- **FAB**：在“当前播放位置”直接新建 2 秒字幕，符合边看边打字的移动场景（桌面版需在列表右键插入）。
- **大触控目标 + 步进按钮横滑**：±1s/±1f 等密集小按钮以可横滑 Row 呈现，避免小屏拥挤。
- **SAF 文件访问**：不申请存储权限；`takePersistableUriPermission` 保证最近文件可直接重新打开。
- **选择器停在“最后浏览的文件夹”**：桌面版由资源管理器记住位置，手机端没有这层，改为自己记：每次**用户亲手**打开文件/授权文件夹后，由文档 id 反推所在目录（`Saf.folderOf` / `Saf.parentDocId` / `Saf.folderDocIdForTree`）写入 `Prefs.lastFolderUri`，下次构造 `OPEN_DOCUMENT` / `OPEN_DOCUMENT_TREE` / `CREATE_DOCUMENT` 时通过 `EXTRA_INITIAL_URI` 传回。自动配对的媒体/字幕不写这条记录，否则刚浏览到的目录会被别的目录覆盖。关键坑：各家 ROM 认的 **URI 写法**不一样——Android 14 原版选择器只认 document URI（tree URI 会被忽略、退回“近期的文件”），小米/澎湃 OS 这类改写过的选择器反馈相反。写法无法自动判定（本仓库那台模拟器的镜像 brand 也是 REDMI，按品牌猜会猜错），所以默认沿用实测有效的 document 写法，另在设置里提供「文档写法 / 文件夹写法 / 已授权目录」三种手动切换，并打印 `SEED_FOLDER` 日志便于实机排查。三种都无效即该 ROM 忽略起始位置，替代路线是打开/另存为时请求**可持久化**读写授权，让首页「最近打开 / 继续上次」越过系统选择器直达文件。`OPEN_DOCUMENT_TREE` 只能停在目标文件夹的上一级（目标文件夹本身可见、可选）。
- **中文本地化**：全部 UI 字符串中文，GB18030 编码兜底，句首大写转换不破坏 CJK。

## 4. 未复刻 / 有意简化

- OCR、语音识别（桌面版用 Tesseract）、翻译服务、HARD/soft 字幕导出、视频帧提取——均超出“浏览/查看/修改”范围。
  其中语音转文字曾在早期版本试探性实现，1.3 起**已完整移除**（无相关代码、权限与入口）。
- 280+ 格式 → 4 种最常用；ASS 样式卡只保留头部透传与 `\N`/`{\an}` 基本处理（不解析完整 Style/Dialogue 字段语义）。
- 批量关键帧同步（桌面 SyncPoint）未实现；时间调整用“平移 + 逐行微调”覆盖主要需求。
