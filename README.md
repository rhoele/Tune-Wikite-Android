# Tune Wikite（Classic Wiki）

一个面向网易云音乐「曲库共建」场景的 Android 客户端，由早期单曲百科查询原型 `曲库共建`（`com.auramusic.wiki`）演进而来，支持歌曲百科查询、个人贡献与审核结果管理、波形试听/评论/歌单互动、SoundCloud 封面与音源下载及专辑批量补全上传。

## 双界面体系与核心功能

提供 **两套完整 UI 自由切换**（入口：**设置 → 外观 → 界面风格**，共用同一套业务、账号与本地数据，切换不丢登录态与草稿；`v1.3.0` 首次进入提供一次性更新亮点抽屉并可一键体验 COUI 17）：

- **Tune Wikite 原版（Material 3 Expressive）**：深浅色模式、HCT 动态调色板、悬浮/贴底底栏、分场景触感与动效调节；
- **COUI 风格（ColorOS 17 / `coui-ui 2.1.0`）**：悬浮导航栏、实时材质动态模糊（Android 13+ 且支持 `RuntimeShader` 时启用，低版本自动降级为清晰不透明材质）、轮廓光、COUI 预设配色/跟随 Material 切换，以及完整业务页与抽屉体系。

主要能力一览：

- **「我的贡献」五手势与快捷互动**：单击、双击、长按、左滑、右滑均可自定义绑定贡献表单预览、音频预览、加入歌单、独立收藏专辑、智能查看/发布固定评论、网易云 App 直达（`orpheus://`）或复制链接；支持按分类、审核状态与日期区间筛选检索。
- **真实响度波形音频试听与悬浮封面**：支持单曲与专辑全碟队列试听、进度拖动、本地磁盘缓存与多选曲目入单；COUI 模式支持封面主色动态氛围光与记忆停靠位置的边缘吸附悬浮封面，跨页及看评论时持续续播。
- **官方评论与原地表情渲染**：支持单曲/专辑评论查看、发表、楼中楼回复、点赞、复制、删除与固定评论发前确认；内置 60 枚超分锐化官方经典表情并同步云端动态表情目录，支持输入框原地直接渲染与整枚原子退格。
- **歌单管理与独立收藏专辑**：支持「固定歌单直写 / 每次选择」双模式、多选全选、并发写入、自动去重与官方「已全部添加 / 已含 X/N 首」状态显示；支持直接收藏/取消收藏专辑实体。
- **声云下载与专辑批量上传**：基于 Cronet + WebView 兜底的 SoundCloud / Lucida 封面与音源解析下载，支持多曲目展开选曲、本地溯源索引精准复用、降级声云直连提醒与一键重下、6 项独立可选传入（封面/音频/资料来源/专辑名/发行日期/介绍）；专辑上传支持多通道并发隔离、1:1 三分网格封面裁剪、文件夹按曲号排序批量导入及艺人分享链接/ID 智能解析；内置白名单进度统计、歌曲百科（含 `163cn.tv` 短链解析）与本地 JSON 配置备份恢复。

> **界面演示**：各版本实机录屏与宣传短片请见对应版本的 [GitHub Releases](https://github.com/rhoele/Tune-Wikite-Android/releases) 页面。

## 系统要求

- Android 8.0（API 26）及以上
- 需要网络；歌曲百科可免登录查询，其余功能需要登录网易云账号

## 安装与升级

1. 在 GitHub Releases 页面下载最新 APK。
2. 点击安装（首次需要允许「安装未知来源应用」）。
3. **升级时直接覆盖安装即可，不要卸载旧版**：卸载会一并清除本机凭据、贡献缓存和已下载文件。
4. 覆盖升级要求新旧 APK 使用同一签名密钥。若提示「应用未安装 / 签名不一致」，说明安装包来自不同签名，请先通过「设置 → 配置备份」导出配置后再处理。
5. 也可以直接用应用内「设置 → 检查更新」：读取本仓库的最新 Release，下载安装包后交给系统安装器完成覆盖升级。

## 首次运行可能需要的权限

| 权限 | 用途 | 是否必须 |
|---|---|---|
| 通知（Android 13+） | 审核结果提醒 | 可选，拒绝后仍可在应用内查看 |
| 忽略电池优化 | 后台定时检查审核结果 | 可选，在「设置 → 后台审核提醒」中开启 |
| 安装未知应用 | 应用内更新时启动系统安装器 | 可选，仅使用「检查更新」时需要 |
| 网络 | 全部在线功能 | 必须 |

应用**不申请**存储读写权限：下载文件保存在应用专用外部目录，导出副本通过系统文件选择器（SAF）完成。

## 数据与隐私

- 登录凭据（Cookie）只保存在本机应用私有目录的 SharedPreferences 中，仅用于向网易云音乐发送登录态请求，不会上传到其它服务器。
- 应用已关闭 Android 自动备份（`allowBackup=false`），凭据与下载文件不会进入云端备份或换机迁移。
- 下载的封面/音频默认位于 `Android/data/com.auramusic.wiki.classic/files/` 下，卸载应用会一并清理；选择自定义目录后会在该目录额外导出一份副本（由用户自行管理）。
- 可选的推送能力（`v1.3.0` 默认关闭）：默认构建不启用远程推送且跳过 `google-services` 插件，仅保留本机后台定时轮询审核结果；仅当构建时显式传入 `ENABLE_FCM=true`、合法的 `FCM_SERVER_BASE_URL` 且本机存在 `app/google-services.json` 时，才会启用远程推送并上报 FCM 令牌、设备标识与网易云用户 ID 到自建服务。
- 应用不含广告 SDK、统计 SDK 或崩溃上报 SDK。

## 从源码构建

```powershell
# 调试包
.\gradlew.bat assembleDebug

# 性能测试包（ART AOT，R8 裁剪，debuggable=false + debug 签名）
.\gradlew.bat assembleProfileable

# 正式包（需要签名配置，见下）
.\gradlew.bat assembleRelease
```

构建环境：JDK 17、Android SDK（`compileSdk 37`，`minSdk 26` / `targetSdk 34`）、Gradle Wrapper 自带版本（Gradle 8.14.3 / AGP 8.13.2 / Kotlin 2.4.10）。

### 签名配置

正式版必须使用固定的签名密钥，且**密钥与密码不得提交到仓库**。二选一：

1. 在仓库根目录创建 `keystore.properties`（已被 `.gitignore` 忽略）：

```properties
storeFile=C:/secure/kukugongjian-release.jks
storePassword=******
keyAlias=kukugongjian
keyPassword=******
```

2. 或通过环境变量注入（适合 CI）：`KEYSTORE_FILE`、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`。

首次生成密钥（只做一次，然后离线备份 `.jks` 与密码）：

```powershell
keytool -genkeypair -v -keystore kukugongjian-release.jks -alias kukugongjian `
  -keyalg RSA -keysize 4096 -validity 36500 `
  -storepass <密码> -keypass <密码> `
  -dname "CN=KuKuGongJian, O=KuKuGongJian, C=CN"
```

未提供签名配置时 `assembleRelease` 仍可成功，但产物是 `app-release-unsigned.apk`，不能分发。

### 推送（可选，v1.3.0 默认关闭）

默认构建不启用远程 FCM 推送，也不加载 `google-services` 插件；审核结果提醒默认走本机后台定时轮询。确需自建推送联调或部署时，需自行准备本机 `app/google-services.json`（不提交仓库）并显式传入开关：

```powershell
.\gradlew.bat assembleRelease -PENABLE_FCM=true -PFCM_SERVER_BASE_URL=https://your-host
```

`release` 只接受 `https://` 地址；`debug` 传入 `-PENABLE_FCM=true` 时默认使用 `http://127.0.0.1:8787`，配合 `adb reverse tcp:8787 tcp:8787` 做本地联调。服务端源码位于 `server/fcm`（Node.js）。

## 版本与发布

- 包名：`com.auramusic.wiki.classic`
- 版本号在 `app/build.gradle` 的 `defaultConfig` 中维护；每次发布需递增 `versionCode`，否则无法覆盖安装。
- 发布产物命名约定：`TuneWikite-v<版本号>-release.apk`，发布时附上 SHA-256 校验值。
- 发布前检查：`versionName` 与 tag 一致、`versionCode` 已递增；`RELEASE_NOTES.md` 中仓库内的 SHA-256 是占位值（64 个 0，不要手填），走 Actions 发布时由工作流在构建后替换成该次 APK 的实际校验和，只有手动上传 Release 时才需要自行替换；应用内「检查更新」以 Release tag 为版本源，tag 与 `versionName` 不一致会导致用户被反复提示更新。

## 已知限制

- 声云解析依赖第三方服务（`lucida.to`），其可用性不受本应用控制；SoundCloud `policy=SNIP` 曲目仅提供 30 秒试听。
- 音频预览为应用内快捷试听，暂未接入系统锁屏媒体播控（`MediaSession`）、ColorOS 媒体云/流体云或声云下载/专辑上传常驻实时进度通知。
- 远程 FCM 推送在 `v1.3.0` 默认关闭；后台审核提醒依赖本机定时轮询与系统省电策略白名单。
- 正式发布包已启用 R8 代码收缩与中英文资源裁剪（`resourceConfigurations` 仅保留中文与英文）。
- 未适配 Google Play 的分发要求（`targetSdk` 仍为 34）。

## 开源依赖与致谢

### 直接集成的开源库与字体

- **[suqi8/coui](https://github.com/suqi8/coui)**（`io.github.suqi8.coui.kmp 2.1.0`）：COUI 17（ColorOS 17）Compose Multiplatform 组件库、设置项、图标与动态模糊材质。
- **AndroidX / Jetpack Compose & Material Components for Android**（Apache-2.0）：原版 Material 3 Expressive 界面、HCT 调色板与 Compose 宿主。
- **Chromium Cronet**（`play-services-cronet` / `cronet-api`）：与 WebView 同源的 Chromium TLS/HTTP2 网络栈。
- **[ZXing Core](https://github.com/zxing/zxing)**（Apache-2.0）：扫码登录二维码生成。
- **[DM Sans](https://github.com/googlefonts/dm-fonts)**（SIL OFL 1.1，随包附 `assets/licenses/OFL-DMSans.txt`）与 **Material Symbols Rounded**（Apache-2.0）：应用字体与原版矢量图标。
- **Firebase Cloud Messaging SDK**（Apache-2.0）：可选推送构建能力（默认关闭）。

### 设计、交互与工程参考（仅借鉴思路，未复用源码）

- **[sentacraft/corner-dots](https://github.com/sentacraft/corner-dots)**：多状态拓扑粒子指示器动效思路。
- **[Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)**：液态玻璃多层渲染分层思路。
- **[suqi8/OShin](https://github.com/suqi8/OShin)** 与 **LuckyTool**：ColorOS / COUI 视觉规律与静止零重绘性能规范参考。
- **[Huliang2597/olbyine-music](https://github.com/Huliang2597/olbyine-music)**：材质模糊档位、分场景触感、悬浮封面交互与本地配置备份的功能体验灵感参考。
- **Deadliner** 与 **InstallerX Revived**：原版 Material 3 Expressive 设置页与色彩卡片视觉参考。
- **Jude-A/lucidadl**、**chris-wolf/autostart_settings**、**yonif8/sidequest**（ADR-0010）：Lucida 解析链路与各厂商后台自启动页面安全回退方案参考。
- **NeteaseCloudMusicApiEnhanced/api-enhanced**、**Binaryify/NeteaseCloudMusicApi**、**nonhana/hana-music-api**：社区接口参数与风控机制文档参考（全部加密与请求均独立实现）。

### 第三方服务

- **网易云音乐**（曲库共建、评论、歌单、收藏、云小编与官方表情资源）、**`ne.cdgz.top`**（免登录单曲百科聚合查询）、**SoundCloud / Lucida**（声云封面与音源解析）、**GitHub Releases API**（应用内检查更新）。

## 免责声明与反馈

- 本项目为非官方第三方客户端，与网易云音乐、SoundCloud 及 OPPO / ColorOS 无任何官方关联，仅用于学习与曲库共建效率辅助；请遵守各平台服务条款。
- 若通过 GitHub 仓库分发，请在仓库的 Issues 中提交问题，并附上机型、系统版本、应用版本与复现步骤。
