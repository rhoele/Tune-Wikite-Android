# Tune Wikite（Classic Wiki）

一个面向网易云音乐「曲库共建」场景的 Android 客户端，由早期单曲百科查询原型 `曲库共建`（`com.auramusic.wiki`）演进而来，支持歌曲百科查询、个人贡献与审核结果管理、波形试听/评论/歌单互动、SoundCloud 封面与音源下载及专辑批量补全上传。

> **当前版本基线**：`v1.3.2`（`versionCode 10302`），版本变更详见 [CHANGELOG.md](CHANGELOG.md) 与 [RELEASE_NOTES.md](RELEASE_NOTES.md)。
>
> **相关合规文档**：[第三方开源声明与项目溯源（THIRD_PARTY_NOTICES.md）](THIRD_PARTY_NOTICES.md) · [数据与隐私说明（PRIVACY.md）](PRIVACY.md) · **项目许可证**：延续历史版本发布姿态（仓库无根目录 `LICENSE` 文件，项目自有代码保留所有权利）。

## 双界面体系与自适应布局

提供 **两套完整 UI 自由切换**（入口：**原版：设置 → 外观 → 界面风格**；**COUI：设置主页顶部「界面风格」**），共用同一套 Java/Kotlin 业务、网络与持久化数据层，并通过 `UiSwitchDraftStore` 与共享逻辑 Tab（`ui_last_logical_tab_v1`）在跨 UI 切换或重建时保留未提交工作区草稿与当前标签页状态（切换不丢失登录态与草稿；`v1.3.0` 起首次进入提供一次性更新亮点抽屉并可一键体验 COUI 17）：

- **Tune Wikite 原版（Java + Views/XML，Material 3 Expressive）**：深浅色模式、HCT 动态调色板、悬浮/贴底底栏、分场景触感与动效调节、底部/侧栏复点回顶；
  - **横屏与大屏侧栏布局**：接入 `ExpressiveNavBar` 竖向导航轨模式（配合可选 `BackdropBlurView` 玻璃材质）、内容区居中的悬浮分页胶囊，以及右下角紧凑胶囊迷你播放器（`MiniAudioBar` / `ClassicMiniPlayerCoordinator`），支持跨 Tab 续播、拖动进度、防重叠避让与旋转状态保持。
- **COUI 风格（Jetpack Compose Multiplatform，`io.github.suqi8.coui.kmp 2.1.0` / ColorOS 17）**：悬浮导航栏 / 横屏胶囊侧栏、实时材质动态模糊（仅在 Android 13+ 且 `isRuntimeShaderSupported()` 为真时启用 `coui-blur`，低版本或不支持设备自动降级为清晰不透明材质）、轮廓光、COUI 预设配色/跟随 Material 切换、外观实时预览卡以及完整业务页与抽屉体系。
- **大屏 / 平板 / 横屏双栏支持（`WindowLayoutMetrics`）**：
  - 歌曲百科 `>= 720dp` 启用 Supporting Pane 左右双栏 + 2 列资料网格；
  - 「我的贡献」`>= 680dp` 启用 2 列卡片网格（COUI 横屏支持筛选左栏 + 列表右栏）；
  - 声云下载、专辑上传与设置主页/二级页在宽屏下自动重组为 2 栏工作台或 2 列设置网格；
  - 音频试听、评论区、贡献表单、固定评论发前核对、歌单选择与审核收件箱抽屉均适配宽屏 2 栏 / 2 列高密面板。

## 核心业务能力一览

- **「我的贡献」五手势与快捷互动**：单击、双击、长按、左滑、右滑均可自定义绑定贡献表单预览、音频预览、加入歌单、独立收藏专辑、智能查看/发布固定评论、网易云 App 直达（`orpheus://`）或复制链接；支持按分类、审核状态与日期区间筛选检索。
- **真实响度波形音频试听与悬浮封面**：支持单曲与专辑全碟队列试听、进度拖动、本地磁盘缓存、音频焦点（`AUDIOFOCUS_GAIN_TRANSIENT`）与拔耳机降噪中断（`ACTION_AUDIO_BECOMING_NOISY`）及多选曲目入单；Classic 横屏支持右下角紧凑迷你播放器，COUI 模式支持封面主色动态氛围光与记忆停靠位置的边缘吸附悬浮封面，跨页及看评论时持续续播。
- **官方评论与原地表情渲染**：支持单曲/专辑评论查看、发表、楼中楼回复、点赞、复制、删除与固定评论发前确认；内置 60 枚超分锐化官方经典表情并同步云端动态表情目录，支持输入框原地直接渲染与整枚原子退格。
- **云小编年度共建报告与分享工坊**：支持按年份回顾个人曲库共建数据、采纳率、贡献领域分布、积分轨迹、里程碑与代表作品墙；提供沉浸故事模式（可自定义故事模块编排）、数据明细页（支持隐私安全 CSV 导出）以及多画幅分享工坊（`9:16 竖版`、`1:1 方图`、`4:5 热力`、`3:2 横版`、`16:9 宽屏`、`9:16 作品墙`，支持 Bento 预设、自由拖拽跨页排版、模块尺寸调整与撤销/重做）。
- **歌单管理、新建歌单与批量收藏队列**：支持在收藏抽屉直接新建公开/隐私歌单、「固定歌单直写 / 每次选择」双模式、多选全选、自动去重与官方「已全部添加 / 已含 X/N 首」状态显示；新增持久化批量收藏队列与执行记录抽屉，支持逐曲状态查看、整批续传与单曲重试；支持直接收藏/取消收藏专辑实体。
- **声云下载与专辑批量上传**：基于 Cronet + WebView 兜底的 SoundCloud / Lucida 封面与音源解析下载，支持多曲目展开选曲、本地溯源索引精准复用、降级声云直连提醒与一键重下、6 项独立可选传入（封面/音频/资料来源/专辑名/发行日期/介绍）；专辑上传支持多通道并发隔离、1:1 三分网格封面裁剪、文件夹按曲号排序批量导入及艺人分享链接/ID 智能解析；内置白名单进度统计、歌曲百科（含 `163cn.tv` 短链解析）与本地 JSON 配置白名单备份恢复。
- **后台审核提醒（D4 尽力而为基线 + 可选精确唤醒增强）**：由前台轮询服务（`AuditPollingService`）、持久化保活任务（`KeepAliveJobService`）与离线闹钟接收器（`AuditAlarmReceiver`）协同提供本地后台审核状态检查；在 Android 12+ 上若用户或系统放行可选 `SCHEDULE_EXACT_ALARM` 权限，则使用 `setExactAndAllowWhileIdle` 以减轻 OEM 系统（如 ColorOS）对非精确闹钟的数小时或数天顺延，未授权或被撤销时自动回退到 `setAndAllowWhileIdle`。**后台送达仅作尽力而为（best-effort），不承诺任何 OEM 设备上的准点唤醒或必达**，实际表现仍受网络、电池优化白名单、厂商后台冻结策略及用户「强行停止」等系统限制影响。

> **界面演示**：各已发布版本的说明与安装包请见 [GitHub Releases](https://github.com/rhoele/Tune-Wikite-Android/releases) 页面。

## 系统要求

- Android 8.0（API 26）及以上（`minSdk 26` / `targetSdk 34` / `compileSdk 37`）
- 需要网络；歌曲百科可免登录查询，其余功能需要登录网易云账号

## 安装与升级

1. 在 GitHub Releases 页面下载最新 APK。
2. 点击安装（首次需要允许「安装未知来源应用」）。
3. **升级时直接覆盖安装即可，不要卸载旧版**：卸载会一并清除本机凭据、贡献缓存和已下载文件。
4. 覆盖升级要求新旧 APK 使用同一签名密钥。若提示「应用未安装 / 签名不一致」，说明安装包来自不同签名，请先通过「设置 → 配置备份」导出配置后再处理。
5. 也可以直接用应用内「设置 → 检查更新」：读取本仓库的最新 Release，下载安装包后交给系统安装器完成覆盖升级。

## 权限说明

应用在 `AndroidManifest.xml` 中声明的权限及用途如下（完整清单与数据细节见 [PRIVACY.md](PRIVACY.md)）：

| 权限 | 用途 | 是否必须 |
|---|---|---|
| 网络与网络状态（`INTERNET`、`ACCESS_NETWORK_STATE`） | 全部在线接口、封面/音源加载与更新检查 | 必须 |
| 通知（`POST_NOTIFICATIONS`，Android 13+） | 审核结果提醒与前台轮询状态通知 | 可选，拒绝后仍可在应用内查看 |
| 前台服务 / 开机广播 / 唤醒锁（`FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_DATA_SYNC`、`RECEIVE_BOOT_COMPLETED`、`WAKE_LOCK`） | 后台定时检查审核结果并在重启后恢复调度 | 仅开启后台审核提醒时使用 |
| 闹钟和提醒（`SCHEDULE_EXACT_ALARM`，Android 12+） | 可选精确唤醒增强，减少厂商系统把后台检查延迟数小时或数天 | 可选，未授权自动降级为尽力而为闹钟 |
| 忽略电池优化（`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`） | 在「设置 → 后台审核提醒」中引导加入系统电池优化白名单 | 可选 |
| 安装未知应用（`REQUEST_INSTALL_PACKAGES`） | 应用内更新时把下载好的 APK 交给系统安装器 | 可选，仅使用「检查更新」时需要 |

应用**不申请**存储读写、媒体库、位置、相机或麦克风权限：下载文件保存在应用专用外部目录，文件夹导入与文件导出均通过系统文件选择器（SAF）/ 系统照片选择器完成。

## 数据与隐私摘要

- 登录凭据（Cookie）只保存在本机应用私有目录的 SharedPreferences 中，仅用于向网易云音乐发送登录态请求，不会上传到开发者或其他无关服务器。
- 应用已关闭 Android 自动备份（`android:allowBackup="false"`），凭据与下载文件不会进入系统云端备份或换机迁移。
- 下载的封面/音频默认位于 `Android/data/com.auramusic.wiki.classic/files/` 下，卸载应用会一并清理；选择自定义 SAF 目录后会在该目录额外导出一份副本（由用户自行管理）。
- 可选的推送能力（`v1.3.0` 起默认关闭）：默认构建不启用远程推送且完全跳过 `com.google.gms.google-services` 插件，仅保留本机后台轮询；仅当构建时显式传入 `ENABLE_FCM=true`、合法的 `FCM_SERVER_BASE_URL` 且本机存在 `app/google-services.json` 时，才会启用远程推送并上报 FCM 令牌、随机设备标识、版本与可选网易云用户 ID 到自建服务。
- 应用不含广告 SDK、统计分析 SDK 或第三方崩溃上报 SDK，不采集开发者遥测数据。

完整本地存储项、权限清单与网络目标域名列表请见 **[PRIVACY.md](PRIVACY.md)**。

## 从源码构建

```powershell
# 调试包
.\gradlew.bat assembleDebug

# 性能测试包（ART AOT，R8 裁剪，debuggable=false + debug 签名）
.\gradlew.bat assembleProfileable

# 正式包（需要签名配置，见下）
.\gradlew.bat assembleRelease
```

工具链与构建环境（与 `build.gradle` / `app/build.gradle` / `gradle-wrapper.properties` 一致）：

- **JDK**：17
- **Android Gradle Plugin (AGP)**：`8.13.2`
- **Gradle Wrapper**：`8.14.3`
- **Kotlin / Compose Compiler 插件**：`2.4.10`
- **Compose BOM**：`2026.05.00`
- **SDK**：`compileSdk 37`（本机需安装 `platforms;android-37.0`）、`minSdk 26`、`targetSdk 34`

### 签名配置与正式发行入口

正式版必须使用固定的签名密钥，且**密钥与密码不得提交到仓库**。

- **唯一正式发行签名入口**：**GitHub Actions（`.github/workflows/release.yml`）**。推送正式版本 Tag（如 `v1.3.2`）后，由工作流通过仓库受保护 Secrets 注入签名密钥完成正式签名构建、`SHA256SUMS.txt` 生成与 GitHub Release 发布。
- **本机签名（受控备用方案）**：仅在排查或应急场景下由负责人于本机临时启用，二选一：

1. 在仓库根目录创建 `keystore.properties`（已被 `.gitignore` 忽略）：

```properties
storeFile=C:/secure/kukugongjian-release.jks
storePassword=******
keyAlias=kukugongjian
keyPassword=******
```

2. 或通过环境变量注入（适合 CI）：`KEYSTORE_FILE`、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`。

未提供签名配置时 `assembleRelease` 仍可成功，但产物是 `app-release-unsigned.apk`，不能分发。

### 推送（可选，v1.3.0 起默认关闭）

默认构建不启用远程 FCM 推送，也不加载 `google-services` 插件；审核结果提醒默认走本机后台轮询。确需自建推送联调或部署时，需自行准备本机 `app/google-services.json`（不提交仓库）并显式传入开关：

```powershell
.\gradlew.bat assembleRelease -PENABLE_FCM=true -PFCM_SERVER_BASE_URL=https://your-host
```

`release` 只接受 `https://` 地址；`debug` 传入 `-PENABLE_FCM=true` 时默认使用 `http://127.0.0.1:8787`，配合 `adb reverse tcp:8787 tcp:8787` 做本地联调。服务端源码位于 `server/fcm`（Node.js `>=18`）。

## 版本与发布

- 包名：`com.auramusic.wiki.classic`
- 当前版本配置：`versionCode 10302`、`versionName "1.3.2"`（维护于 `app/build.gradle` 的 `defaultConfig`；每次正式发布需递增 `versionCode`，否则无法覆盖安装）。
- 发布产物命名约定：`TuneWikite-v<版本号>-release.apk`，发布时附上 `SHA256SUMS.txt` 校验值。
- 发布流程说明：`RELEASE_NOTES.md` 中仓库内的 SHA-256 为 64 个 `0` 的占位值，不要手填；通过 GitHub Actions（`.github/workflows/release.yml`）打 Tag 发布时由工作流在构建后自动替换为实际校验和。应用内「检查更新」以 GitHub Release Tag 为版本源，Tag 须与 `versionName` 保持一致。

## 已知限制

- 声云解析依赖第三方服务（`lucida.to` / `lucida.su`），其可用性不受本应用控制；SoundCloud `policy=SNIP` 曲目仅提供 30 秒试听。
- 音频预览为应用内快捷试听，暂未接入系统锁屏媒体播控（`MediaSession`）、ColorOS 媒体云/流体云或声云下载/专辑上传常驻实时进度通知。
- 远程 FCM 推送默认关闭；后台审核提醒依赖本机尽力而为轮询、系统省电策略白名单与可选精确闹钟授权，无法绕过用户「强行停止」或 OEM 深度冷冻策略。
- 正式发布包已启用 R8 代码收缩与中英文资源裁剪（`resourceConfigurations` 仅保留 `zh`、`zh-rCN`、`en`）。
- 尚未针对 Google Play 分发要求升级 `targetSdk`（当前为 34）。

## 开源依赖、声明与许可证

- **第三方依赖清单与溯源**：完整 Maven/npm 依赖版本、195 个运行时传递依赖 POM 核验结果、字体声明及项目演进溯源见 **[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)**。
- **项目许可证**：延续历史版本发布姿态，仓库根目录不附带开源 `LICENSE` 文件；项目自有源代码保留所有权利（All Rights Reserved），未经项目所有者书面授权请勿视为附带特定开源协议的再分发许可。

## 免责声明与反馈

- 本项目为非官方第三方客户端，与网易云音乐、SoundCloud 及 OPPO / ColorOS 无任何官方关联，仅用于学习与曲库共建效率辅助；请遵守各平台服务条款。
- 若通过 GitHub 仓库分发，请在仓库的 Issues 中提交问题，并附上机型、系统版本、应用版本与复现步骤。
