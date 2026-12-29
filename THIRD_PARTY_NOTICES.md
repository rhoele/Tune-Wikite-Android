# Third-Party Notices & Project Provenance

本文档记录 `Tune Wikite`（`com.auramusic.wiki.classic`）仓库中实际声明的构建与运行时依赖、打包字体/图标资源、可选自建服务端依赖，以及基于仓库现有审计资料整理的原始项目演进溯源信息。

> **项目许可证状态：延续历史版本姿态（未附加开源许可证 / All Rights Reserved）**
> 经项目所有者确认，本仓库自 `v1.0.0` 起延续无根目录 `LICENSE` 文件的发布姿态：项目自有源代码保留所有权利，未经项目所有者书面授权不代表授予第三方开源再分发许可。本文件用于履行所集成第三方组件与随包资源的署名及许可证披露义务。

---

## 一、原始项目溯源（Project Provenance）

以下事实全部来自仓库现有分析与审计归档文件（`功能差异分析报告.md`、`发布与更新通道评估报告.md`、`dual-ui-audit/00_EXECUTIVE_SUMMARY.md`、`dual-ui-audit/01_ARCHITECTURE_AND_UI_MAPPING.md`、`dual-ui-remediation/18_PHASE_B_AND_RAIL_CLOSURE.md`、`handoff/releases/v1.3.1/RELEASE_PROVENANCE.md` 与 `handoff/releases/v1.3.1/AUTHORIZATION_EVIDENCE.md`）：

1. **早期原型与功能基线**：
   - 本项目最初参考并演进自早期单曲百科查询应用「曲库共建」（包名 `com.auramusic.wiki`，参考版本 `v1.1.2` / `versionCode 106`，对接免登录聚合接口 `https://ne.cdgz.top/api/contribution`）。
   - 独立客户端包名定为 `com.auramusic.wiki.classic`（初始版本 `1.0.0` / `versionCode 1`，于 `2026-10` 起以原版 Android Views/XML 实现「我的贡献」「审核后台轮询」「设置」等核心共建能力，并逐步补齐百科查询、登录、声云下载与专辑上传）。
2. **字体合规替换**：
   - 早期开发评估报告（`2026-10-22` `发布与更新通道评估报告.md`）曾指出原型中残留的 Spotify Mix 专有字体存在分发版权风险；此后已从资源目录移除，并于 `v1.3.0` 前替换为开源 **DM Sans** 字体及完整 `SIL OFL 1.1` 文本（`app/src/main/assets/licenses/OFL-DMSans.txt`）。
3. **双 UI 架构演进**：
   - 引入 **COUI 17**（`io.github.suqi8.coui.kmp 2.1.0`）Compose Multiplatform 界面体系，与原版 **Material 3 Expressive**（Java + Views/XML）形成双前端共存架构，共用同一套业务、网络与持久化存储层（`WikiPrefs`、`SessionManager`、`ContributionRepository` 等）。
4. **当前仓库基线与治理记录**：
   - Git 远端仓库：`https://github.com/rhoele/Tune-Wikite-Android.git`。
   - 当前最新已打 Tag 并推送到 `origin/main` 的基线为 `v1.3.1`（commit `2dff70157a0e948a0bdcdc1f2e3f1b80ed3e120d`，`versionCode 10301`，`2026-12-23`）。
   - `handoff/releases/v1.3.1/AUTHORIZATION_EVIDENCE.md` 记录了对 `v1.3.1` 自动发版触发链路（`.github/workflows/release.yml`）的溯源核查与授权证据缺口（`NO_EVIDENCE_FOUND`），并据此建立了 `handoff/RELEASE_AUTHORIZATION_POLICY.md`。
   - 当前版本基线为 `v1.3.2`（`versionCode 10302`，基于 `v1.3.1` / `2dff701` 演进，新增云小编年度共建报告与分享工坊、新建歌单与批量收藏队列、双 UI 一致性加固、大屏/横屏自适应双栏与后台审核提醒可靠性修复）。

---

## 二、Android 应用直接依赖（`app/build.gradle`）

以下依赖均直接取自 `app/build.gradle`（版本 `1.3.2` / `10302` 基线）；许可证字段来自本机 Gradle 缓存中对应版本的实际 Maven `.pom` 声明（含递归父 POM 继承解析）。

### 2.1 运行时 / 实现依赖（`implementation`）

| 上游项目 / 组件 | Maven 坐标 | 声明版本 | 已核验许可证（来源：Maven POM） | 用途说明 |
| --- | --- | --- | --- | --- |
| Android AppCompat Library | `androidx.appcompat:appcompat` | `1.6.1` | `Apache-2.0`（The Apache Software License, Version 2.0） | 原版 Activity / Toolbar / 兼容性基础组件 |
| Material Components for Android | `com.google.android.material:material` | `1.13.0` | `Apache-2.0` | 原版 Material 3 Expressive 组件、动态取色与主题 |
| AndroidX RecyclerView | `androidx.recyclerview:recyclerview` | `1.3.2` | `Apache-2.0` | 贡献列表、设置/选择列表与网格视图 |
| AndroidX Core | `androidx.core:core` | `1.12.0` | `Apache-2.0` | 系统兼容、通知、FileProvider 与窗口边距工具 |
| AndroidX SwipeRefreshLayout | `androidx.swiperefreshlayout:swiperefreshlayout` | `1.1.0` | `Apache-2.0` | 原版下拉刷新控件 |
| AndroidX Activity | `androidx.activity:activity` | `1.8.0` | `Apache-2.0` | `OnBackPressedCallback` 与预测性返回进度回调 |
| AndroidX Activity Compose | `androidx.activity:activity-compose` | `1.10.1` | `Apache-2.0` | COUI Compose 页面宿主（`ComponentActivity.setContent`） |
| ZXing Core | `com.google.zxing:core` | `3.5.3` | `Apache-2.0`（见 `zxing-parent-3.5.3.pom`） | 网易云扫码登录二维码矩阵生成 |
| AndroidX DocumentFile | `androidx.documentfile:documentfile` | `1.0.1` | `Apache-2.0` | SAF 文件夹树读写（批量导入音频与自定义导出目录） |
| Google Play Services Cronet | `com.google.android.gms:play-services-cronet` | `18.1.0` | `Android Software Development Kit License`（`https://developer.android.com/studio/terms.html`） | 提供与 WebView 同源的 Chromium TLS/HTTP2 网络引擎 |
| Chromium Cronet API | `org.chromium.net:cronet-api` | `119.6045.31` | `Chromium and built-in dependencies`（BSD-style，`https://storage.cloud.google.com/chromium-cronet/android/119.0.6045.31/Release/cronet/LICENSE`） | Cronet Java API 接口定义 |
| Jetpack Compose BOM | `androidx.compose:compose-bom` | `2026.05.00` | `Apache-2.0` | 统一 Compose 相关库版本 |
| Jetpack Compose UI / Foundation / Material3 | `androidx.compose.ui:ui`、`androidx.compose.foundation:foundation`、`androidx.compose.material3:material3` | 由 BOM `2026.05.00` 管理 | `Apache-2.0`（已随全量传递依赖 POM 逐包核验） | Compose 基础布局、绘制、交互与 Material 3 桥接 |
| COUI Compose Multiplatform（`suqi8/coui`） | `io.github.suqi8.coui.kmp:coui-ui` | `2.1.0` | `Apache-2.0`（`https://github.com/suqi8/coui/blob/main/LICENSE`） | COUI 17 核心 UI 组件与主题体系 |
| COUI Preference | `io.github.suqi8.coui.kmp:coui-preference` | `2.1.0` | `Apache-2.0` | COUI 设置页分类与列表项组件 |
| COUI Icons | `io.github.suqi8.coui.kmp:coui-icons` | `2.1.0` | `Apache-2.0` | COUI 矢量图标集 |
| COUI Blur | `io.github.suqi8.coui.kmp:coui-blur` | `2.1.0` | `Apache-2.0` | 基于 `RuntimeShader` 的实时材质模糊（受运行时 API 33+ 门控保护） |
| AndroidX Navigation Event | `androidx.navigationevent:navigationevent` | `1.1.2` | `Apache-2.0` | COUI 弹窗与返回手势事件链路 |
| AndroidX Navigation Event Compose | `androidx.navigationevent:navigationevent-compose` | `1.1.2` | `Apache-2.0` | Compose `NavigationBackHandler` 返回手势适配 |
| Firebase BOM | `com.google.firebase:firebase-bom` | `33.7.0` | `Apache-2.0` | 统一 Firebase Android SDK 版本 |
| Firebase Cloud Messaging | `com.google.firebase:firebase-messaging` | `24.1.0`（由 BOM `33.7.0` 解析） | `Apache-2.0` | 可选远程推送接收 SDK（默认构建跳过 `google-services` 插件且运行时关闭） |

### 2.2 单元测试依赖（`testImplementation`，不打入发布 APK）

| 上游项目 / 组件 | Maven 坐标 | 声明版本 | 已核验许可证（来源：Maven POM） | 用途说明 |
| --- | --- | --- | --- | --- |
| JUnit 4 | `junit:junit` | `4.13.2` | `Eclipse Public License 1.0` | 本地 JVM 单元测试框架 |
| JSON in Java | `org.json:json` | `20231013` | `Public Domain`（POM 声明 `<name>Public Domain</name>`，URL 为 `https://github.com/stleary/JSON-java/blob/master/LICENSE`） | 为 JVM 单元测试提供非桩 `org.json` 实现 |

### 2.3 仪器化测试依赖（`androidTestImplementation`，不打入发布 APK）

以下依赖由 F-08 冒烟测试套件新增于 `app/build.gradle`，已于 2026-12-26 经统一 Gradle 构建拉取至本机缓存并逐一核验 `.pom` 声明：

| 上游项目 / 组件 | Maven 坐标 | 声明版本 | 已核验许可证（来源：Maven POM） | 用途说明 |
| --- | --- | --- | --- | --- |
| AndroidX Test Core | `androidx.test:core` | `1.6.1` | `Apache-2.0`（`core-1.6.1.pom` 已核验） | `ApplicationProvider` 等仪器化测试基础 API |
| AndroidX Test Runner | `androidx.test:runner` | `1.6.2` | `Apache-2.0`（`runner-1.6.2.pom` 已核验） | `AndroidJUnitRunner` 测试运行器 |
| AndroidX Test Rules | `androidx.test:rules` | `1.6.1` | `Apache-2.0`（`rules-1.6.1.pom` 已核验） | JUnit4 Activity/测试规则支持 |
| AndroidX Test Ext JUnit | `androidx.test.ext:junit` | `1.2.1` | `Apache-2.0`（`junit-1.2.1.pom` 已核验） | `AndroidJUnit4` 运行器与 `ActivityScenario` 扩展 |
| Espresso Core | `androidx.test.espresso:espresso-core` | `3.6.1` | `Apache-2.0`（`espresso-core-3.6.1.pom` 已核验） | UI 视图匹配与交互冒烟断言 |

---

## 三、Gradle 构建插件（`build.gradle`）

| 插件 / 项目 | Maven 坐标 | 声明版本 | 已核验许可证 | 说明 |
| --- | --- | --- | --- | --- |
| Android Gradle Plugin (AGP) | `com.android.tools.build:gradle` | `8.13.2` | `Apache-2.0`（POM 已核验） | Android 构建与 R8 工具链 |
| Google Services Gradle Plugin | `com.google.gms:google-services` | `4.4.2` | `Apache-2.0`（POM 已核验） | 条件化插件，仅在 `ENABLE_FCM=true` 且存在 `google-services.json` 时应用 |
| Kotlin Gradle Plugin | `org.jetbrains.kotlin:kotlin-gradle-plugin` | `2.4.10` | `Apache-2.0`（POM 已核验） | Kotlin 编译插件 |
| Kotlin Compose Compiler Gradle Plugin | `org.jetbrains.kotlin:compose-compiler-gradle-plugin` | `2.4.10` | `Apache-2.0`（`compose-compiler-gradle-plugin-2.4.10.pom` 已核验） | Jetpack Compose 编译器插件 |

---

## 四、随包字体与矢量图标资源

| 资源名称 | 仓库内路径 / 位置 | 来源 | 许可证 | 说明 |
| --- | --- | --- | --- | --- |
| **DM Sans**（Regular / Medium） | `app/src/main/res/font/dm_sans_regular.ttf`、`dm_sans_medium.ttf`、`app_display.xml` | The DM Sans Project Authors（`https://github.com/googlefonts/dm-fonts`） | `SIL Open Font License 1.1` | 完整授权全文随包保存在 `app/src/main/assets/licenses/OFL-DMSans.txt` |
| **Material Symbols Rounded** | `app/src/main/res/drawable/` 矢量图标 | Google Material Symbols | `Apache-2.0`（据 `README.md` 与 `发布与更新通道评估报告.md` 记载） | 原版界面及共享图标资源 |

---

## 五、可选自建 FCM 推送服务端（`server/fcm/`）

`server/fcm/` 为独立可选的 Node.js（`>=18`）参考推送服务端，**默认 Android 构建完全不连接该服务**。其 `package.json` 中的直接依赖及 `package-lock.json` 实际解析版本如下：

| npm 包名 | `package.json` 声明范围 | `package-lock.json` 解析版本 | 已核验许可证（来源：`package-lock.json`） | 用途说明 |
| --- | --- | --- | --- | --- |
| `express` | `^4.21.2` | `4.22.3` | `MIT` | HTTP API 路由与中间件 |
| `firebase-admin` | `^13.0.2` | `13.10.0` | `Apache-2.0` | 调用 Firebase Cloud Messaging Admin SDK 发送推送 |
| `https-proxy-agent` | `^7.0.6` | `7.0.6` | `MIT` | 可选出网 HTTP/HTTPS 代理支持 |

---

## 六、全量运行时传递依赖 POM 核验结果（Transitive Dependencies）

1. **Android `releaseRuntimeClasspath` 全量传递依赖（已 100% 完成 POM 逐包核验）**：
   - 核验方法：执行 `.\gradlew.bat :app:dependencies --configuration releaseRuntimeClasspath --no-daemon --console=plain` 导出全部解析工件，并对本机 Gradle 缓存中每一个工件的实际 `.pom`（含递归 `<parent>` 父 POM 继承）逐一解析 `<licenses>` 字段。
   - 核验范围：共解析 **`195`** 个运行时传递工件，**`0` 个未知许可证（`UNKNOWN = 0`）**，未发现任何 GPL / LGPL / AGPL / SSPL 传染性许可证：
     - **`Apache-2.0`（`184` 个工件）**：覆盖全部 `androidx.*`、`com.google.android.material`、`io.github.suqi8.coui.kmp:*`（14 个工件）、`com.google.firebase:*`（11 个工件）、`org.jetbrains.kotlin:*`（4 个）、`org.jetbrains.kotlinx:*`（8 个）、`org.jetbrains.compose.*`（13 个）、`org.jetbrains.androidx.*`（10 个）、`com.google.zxing:core:3.5.3`（继承自 `zxing-parent-3.5.3.pom`）、`com.google.android.datatransport:*`（3 个）、`dev.drewhamilton.poko:*`（2 个）、`com.google.guava:listenablefuture`、`com.google.errorprone:error_prone_annotations`、`javax.inject:javax.inject`、`org.jspecify:jspecify` 及 `org.jetbrains:annotations`。
     - **`Android Software Development Kit License`（`8` 个工件）**：
       - `com.google.android.gms:play-services-base:18.5.0`
       - `com.google.android.gms:play-services-basement:18.4.0`
       - `com.google.android.gms:play-services-cloud-messaging:17.2.0`
       - `com.google.android.gms:play-services-cronet:18.1.0`
       - `com.google.android.gms:play-services-stats:17.0.2`
       - `com.google.android.gms:play-services-tasks:18.2.0`
       - `com.google.firebase:firebase-iid-interop:17.1.0`
       - `com.google.firebase:firebase-measurement-connector:19.0.0`
     - **`MIT`（`2` 个工件）**：
       - `com.materialkolor:material-color-utilities:5.0.0`
       - `com.materialkolor:material-color-utilities-android:5.0.0`
     - **`BSD-style / Chromium`（`1` 个工件）**：
       - `org.chromium.net:cronet-api:119.6045.31`
2. **`server/fcm` 传递依赖（不打入 Android APK）**：`server/fcm/` 为独立可选 Node.js 参考服务端，对 `server/fcm/package-lock.json` 中全部 `"license"` 字段做只读汇总统计共见 `239` 条声明（`MIT` 172、`Apache-2.0` 39、`BSD-3-Clause` 12、`ISC` 11、`BSD-2-Clause` 1、`0BSD` 1），均属宽松开源许可证；该目录不参与 Android 发布包构建。

---

## 七、设计、交互与接口参考（仅借鉴思路，未复用源码）

根据 `README.md` 与源码注释记录，以下外部项目仅作为视觉规律、交互灵感、设备兼容性或公开接口文档参考，**未复制或集成其源码**：

- [sentacraft/corner-dots](https://github.com/sentacraft/corner-dots)：多状态拓扑粒子指示器动效思路
- [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)：液态玻璃多层渲染分层思路
- [suqi8/OShin](https://github.com/suqi8/OShin) 与 LuckyTool：ColorOS / COUI 视觉规律与静止零重绘性能规范参考
- [Huliang2597/olbyine-music](https://github.com/Huliang2597/olbyine-music)：材质模糊档位、分场景触感、悬浮封面交互与本地配置备份功能灵感参考
- Deadliner 与 InstallerX Revived：原版 Material 3 Expressive 设置页与色彩卡片视觉参考
- Jude-A/lucidadl、chris-wolf/autostart_settings、yonif8/sidequest（ADR-0010）：Lucida 解析链路与各厂商后台自启动页面安全回退方案参考
- rhoele/scimg：SoundCloud 原图 CDN 尺寸后缀探测策略参考（`SoundCloudCoverClient.java`）
- NeteaseCloudMusicApiEnhanced/api-enhanced、Binaryify/NeteaseCloudMusicApi、nonhana/hana-music-api：社区接口参数与风控机制文档参考（客户端加密与请求均独立实现）
