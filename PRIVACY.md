# Privacy & Data Disclosure（隐私与数据说明）

本文档说明 `Tune Wikite`（包名 `com.auramusic.wiki.classic`）在设备本地保存的数据、声明的 Android 权限及用途，以及代码中实际会发起的网络请求目标。所有内容均严格依据当前仓库源码与 `app/src/main/AndroidManifest.xml` 核实整理。

---

## 一、遥测、广告与第三方统计声明

- **无开发者遥测**：本应用**不收集**任何开发者遥测数据、使用行为埋点或设备画像信息。
- **无广告与统计 SDK**：源码及 `app/build.gradle` 依赖中**不包含**任何广告 SDK、第三方统计分析 SDK（如友盟、Firebase Analytics 等）或第三方崩溃上报 SDK（如 Crashlytics、Bugly 等）。
- **默认关闭远程推送**：默认构建（`ENABLE_FCM=false`）完全跳过 `com.google.gms.google-services` 插件，不会初始化 Firebase，也不会向任何推送服务端上报令牌或设备标识。

---

## 二、本地存储数据清单

### 2.1 应用私有 `SharedPreferences`（`Context.MODE_PRIVATE`）

| 存储文件名 | 对应源码类 | 存储内容与用途 |
| --- | --- | --- |
| `wiki_settings.xml` | `WikiPrefs`、`SessionManager`、`AppearanceManager`、`AuditInbox`、`RejectArchive`、`DownloadStore` | • 网易云登录凭据（`music_cookie`，含 `MUSIC_U` / `__csrf`）与账号资料缓存（`session_nickname`、`session_user_id`、`session_avatar`、`session_login_time`、`session_login_type`）；<br>• 随机生成的设备标识（`transport_device_id`，用于 EAPI/WEAPI 请求头与可选 FCM 登记）；<br>• 界面风格、调色板、字体/密度、触感/动效、模糊档位、悬浮封面停靠位置、手势映射、固定歌单、固定评论、白名单关注计划、发行公司输入历史；<br>• 后台审核轮询开关/周期、精确闹钟状态记录、审核收件箱缓存（`audit_inbox_items_v1`）、状态快照与去重键（`audit_known_done_keys_v2`）、未通过原因归档（`reject_archive_items_v1`）；<br>• 下载自定义 SAF 目录 URI 与自动清理阈值；<br>• 应用内更新上次检查时间戳与已忽略版本号；<br>• 云小编页面展示开关、自动抽奖与当日已抽奖次数计数；<br>• 跨 UI 切换事务标记（`ui_switch_pending_tx_v1`）与共享逻辑 Tab（`ui_last_logical_tab_v1`）；<br>• 可选 FCM 已上报令牌指纹（`fcm_uploaded_token`，默认构建下为空且不使用）。 |
| `netease_identity.xml` | `NetEaseIdentity` | 本地生成或从网页登录保留的网易云网页会话指纹参数（`ntes_nuid`、`ntes_nnid`、`wnmcid`），仅用于随网易云请求发送。 |
| `public_wiki_queries.xml` | `QueryHistoryStore` | 歌曲百科查询历史（输入文本、歌曲 ID、缓存的百科 JSON、滚动位置及是否已清空当前展示状态 `active_cleared`）。 |
| `comment_rate.xml` | `CommentRateLimiter` | 本地评论防刷频节流时间戳与当前小时已发送计数（`until`、`window_start`、`window_count`）。 |
| `comment_emoji_cache.xml` | `CommentEmojiRegistry` | 网易云官方云端动态表情字典 JSON 缓存及更新时间（24 小时有效期）。 |

### 2.2 应用私有文件目录（`filesDir`）与专用外部目录（`getExternalFilesDir`）

| 路径 / 文件 | 对应源码类 | 存储内容与清理方式 |
| --- | --- | --- |
| `filesDir/soundcloud_download_index_v1.json` | `SoundCloudDownloadIndex` | 本地声云下载溯源索引（曲目 ID、规范链接、本地文件路径、体积、修改时间、音质/格式、声云直连降级标记、封面尺寸与变体信息），用于断点与跨链接精准复用。 |
| `filesDir/ui_switch_workspace_draft_v1.json` | `UiSwitchDraftStore` | 跨 UI 切换与 Activity 重建时的工作区草稿原子快照（专辑表单与声云选曲状态）；**采用字段白名单序列化，严禁写入 Cookie、Token、Session ID 或密码**。 |
| `filesDir/collection_batches_v1.json` | `CollectionBatchStore` | 批量收藏歌单队列与执行记录（按账号 `userId` 隔离，退出登录或切换账号时随 `SessionManager.clearAccountData` 自动清空，**绝不保存 Cookie 或 Token**）。 |
| `Android/data/com.auramusic.wiki.classic/files/sc-cover/` 与 `sc-audio/`（不可用时回退至 `filesDir`） | `DownloadStore` | 下载的 SoundCloud 封面图片与音频文件；位于应用专用目录，**卸载应用会一并清除**。 |
| 用户通过系统文件选择器（SAF）指定的自定义目录 | `DownloadStore` | 当用户在「下载与存储」设置自定义封面/音频目录时，应用会在下载后额外导出一份副本到该目录，由用户自行管理，不随卸载自动删除。 |

### 2.3 临时与缓存目录（`cacheDir`）及 WebView 数据

| 路径 / 存储 | 对应源码类 | 用途与上限 |
| --- | --- | --- |
| `cacheDir/cover-cache/` | `CoverLoader` | 封面与头像原始字节磁盘 LRU 缓存（容量上限 `32 MB`，单张超过 `8 MB` 仅在内存解码不落盘）。 |
| `cacheDir/waveform/<songId>.wf` | `WaveformAnalyzer` | 音频试听响度波形分析缓存文件，自动淘汰较旧条目。 |
| `cacheDir/update/` | `UpdateChecker` | 应用内更新下载的临时 APK；通过 `FileProvider`（`res/xml/file_paths.xml`，`cache-path name="update" path="update/"`）向系统包安装器授予单次读权限。 |
| `cacheDir/annual_report/` | `AnnualReportRepository`、`AnnualReportShareExporter`、`AnnualReportModuleStore` | 按账号与年份隔离的年度共建报告 JSON 快照、模块编排偏好及本地生成的年度分享卡片 PNG 缓存（PNG 最多保留 6 张，自动淘汰旧文件）；分享时仅通过 `FileProvider`（`cache-path name="annual_report" path="annual_report/"`）授予目标应用临时读权限，分享图绝不包含 Cookie、Token、UID 或余额。 |
| `cacheDir/cover-square-*.jpg` 及临时音频/裁剪缓存 | `CoverCropActivity`、`AlbumUploadView`、`SoundCloudDownloader` | 1:1 封面裁剪输出、SAF 文件夹导入的临时拷贝及音频解码/转码临时文件。 |
| 系统 `WebView` 存储（Cookie / 缓存） | `NeteaseWebLoginActivity`、`NetEaseWatchman`、`LucidaBrowser` | 仅在用户执行网易云网页登录、写操作反作弊校验或 Lucida 浏览器人机校验兜底时使用。 |

### 2.4 备份、导出与账号数据清除边界

- **禁止系统云备份**：`AndroidManifest.xml` 显式设置 `android:allowBackup="false"`，避免登录凭据（`MUSIC_U`）与私有下载文件进入 Android 自动云端备份或换机迁移。
- **配置导出白名单**：`SettingsBackupManager` 手动导出 JSON 备份时采用显式白名单，代码层硬性屏蔽 `music_cookie`、`transport_device_id`、`fcm_uploaded_token`、`audit_known_done_keys_v2` 与 `app_update_check_at`。
- **退出登录清理**：用户主动退出登录或切换账号时，`SessionManager.clear` 与 `SessionManager.clearAccountData` 会清除本地 Cookie、账号资料、审核收件箱、未通过原因归档、后台轮询去重记录，以及账号隔离的年度共建报告缓存与临时分享图。
- **第三方作品封面与艺人头像使用边界**：年度共建报告与分享卡片中展示的专辑封面、歌曲封面及艺人头像均实时取自网易云音乐公开 CDN（`*.music.126.net`），版权归原唱片公司、版权方及艺人所有，本应用仅用于用户个人年度贡献回顾与个人非商业分享，不代表已取得第三方二次分发或商业授权。

---

## 三、Android 权限与包可见性清单（`app/src/main/AndroidManifest.xml`）

| 声明项 | 类别 | 实际用途 |
| --- | --- | --- |
| `android.permission.INTERNET` | 普通权限 | 访问网易云音乐接口、免登录歌曲百科接口、SoundCloud/Lucida 解析与 GitHub 更新检查。 |
| `android.permission.ACCESS_NETWORK_STATE` | 普通权限 | 在网络请求及后台检查前判定网络状态。 |
| `android.permission.REQUEST_INSTALL_PACKAGES` | 特殊应用权限（可选） | 仅在用户通过「设置 → 检查更新」下载新版本 APK 后，调用系统安装器完成覆盖安装。 |
| `android.permission.POST_NOTIFICATIONS` | 运行时权限（Android 13+，可选） | 发送后台贡献审核结果通知与前台轮询服务状态通知；拒绝后仍可在应用内查看审核结果。 |
| `android.permission.FOREGROUND_SERVICE` 与 `FOREGROUND_SERVICE_DATA_SYNC` | 普通权限 | 运行 `AuditPollingService` 前台轮询服务（`foregroundServiceType="dataSync"`）。 |
| `android.permission.RECEIVE_BOOT_COMPLETED` | 普通权限 | 设备重启或应用覆盖安装后，由 `AuditAlarmReceiver` 恢复后台审核提醒调度（开启后台审核且已登录时）。 |
| `android.permission.WAKE_LOCK` | 普通权限 | `AuditAlarmReceiver` 与 `KeepAliveJobService` 在执行单轮后台审核检查期间持有短时唤醒锁（最长 `45` 秒），确保检查完成并安全释放。 |
| `android.permission.SCHEDULE_EXACT_ALARM` | 特殊权限（Android 12+，可选） | 仅在用户或系统允许时使用 `setExactAndAllowWhileIdle` 降低厂商系统（如 ColorOS）对非精确闹钟的数天顺延；未授权时自动降级为 `setAndAllowWhileIdle` 尽力而为调度。 |
| `android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | 普通权限（用户触发引导） | 允许用户在「设置 → 后台审核提醒」主动请求加入系统电池优化白名单。 |
| `<queries>`（17 个厂商系统管家包名） | 包可见性声明 | 在 Android 11+ 上仅用于「设置 → 后台审核提醒 → 自启动管理」显式跳转对应 ROM（如 ColorOS / HyperOS / HarmonyOS / OriginOS / OneUI 等）的系统管家设置页。 |

> **未声明权限确认**：本应用**不声明**任何外部存储读写权限（`READ_EXTERNAL_STORAGE` / `WRITE_EXTERNAL_STORAGE`）、媒体读取权限（`READ_MEDIA_*`）、定位、通讯录、电话、相机或麦克风权限。
>
> **传递依赖合并权限补注（`com.google.firebase:firebase-messaging:24.1.0`）**：虽然 `app/src/main/AndroidManifest.xml` 未直接声明且默认构建（`ENABLE_FCM=false`）完全跳过 `com.google.gms.google-services` 插件、运行时亦不初始化 Firebase，但因 `app/build.gradle` 包含可选依赖 `com.google.firebase:firebase-messaging:24.1.0`，Gradle 清单合并阶段会将该 SDK 清单中的 `com.google.android.c2dm.permission.RECEIVE`（以及受 `com.google.android.c2dm.permission.SEND` 保护的 `FirebaseInstanceIdReceiver` 组件）合并至最终编译后的 APK `AndroidManifest.xml`。默认构建下该组件不会被初始化，也不会向 Google 或任何服务端上报推送令牌。

---

## 四、实际网络通信目标域名（基于源码核实）

本应用所有对外请求均使用 HTTPS（仅 `163cn.tv` 短链文本解析与接口返回的少数 `http://*.music.126.net` 资源链接在请求前会自动规范化或升级为 HTTPS；仅本地开发 `debug` 构建开启 FCM 时才允许连接 `127.0.0.1:8787`）。

### 4.1 网易云音乐及相关反作弊 / CDN 服务

在登录、查询个人贡献、评论、歌单互动、专辑上传、云小编中心、试听或解析分享短链时访问：

| 域名 / 主机 | 涉及源码类 | 发送数据与用途 |
| --- | --- | --- |
| `https://music.163.com` | `NetEaseWeApi`、`NetEaseAuthClient`、`NeteaseWebLoginActivity`、`NetEaseWikiClient`、`MusicApiClient`、`CoverResolver`、`NosUploader`、`NetEaseWatchman` | 网页登录（`/m/login`）、二维码登录、个人资料、贡献列表与专辑提交、歌词/音频地址/评论/歌单/收藏、NOS 上传凭证申请与网页代理上传（携带登录 Cookie 与本地指纹）。 |
| `https://interface3.music.163.com` | `NetEaseEapi`、`NetEaseWikiClient`、`CloudEditorClient`、`CommentEmojiRegistry` | EAPI 加密通道请求（贡献列表、云小编资料/签到/积分/排行榜/活动任务、云端表情目录）。 |
| `https://nosup-hz1.127.net` | `NosUploader` | 网易云 NOS 对象存储分块上传专辑封面与音频文件（携带上传令牌 `x-nos-token` 与文件 MD5）。 |
| `https://p1.music.126.net`、`p2.music.126.net`、`s1.music.126.net`、`m*.music.126.net` | `CoverLoader`、`Contribution`、`CommentEmojiRegistry`、`MusicApiClient` | 加载封面图、评论区经典/云端表情图片及试听音频流（无登录 Cookie 上报需求）。 |
| `https://ac.dun.163yun.com`、`https://acstatic-dun.126.net` | `NetEaseGuard`、`NetEaseWatchman` | 获取网易易盾业务号 `YD00000558929251` 对应的反作弊校验脚本（`tool.min.js`）与短时效校验令牌（用于评论、点赞、收藏等写操作）。 |
| `https://163cn.tv`（含输入中出现的 `http://163cn.tv`） | `WikiIdParser` | 仅对用户输入的网易云分享短链跟随重定向以提取歌曲 / 专辑 / 艺人 ID。 |
| `https://y.music.163.com` | `WikiIdParser` | 仅作为分享链接正则解析与构造规范链接的匹配域。 |

### 4.2 免登录歌曲百科聚合服务

| 域名 / 主机 | 涉及源码类 | 发送数据与用途 |
| --- | --- | --- |
| `https://ne.cdgz.top/api/contribution` | `WikiClient`、`CoverLoader` | 仅在用户查询歌曲百科时发送歌曲 ID（`?id=<songId>`）与固定业务标识头（`User-Agent: WikiUploader/1.1.2 (Android; PublicWiki)`），**不携带任何网易云 Cookie 或账号凭据**；若返回封面位于 `ne.cdgz.top` 则通过 `CoverLoader` 加载图片。 |

### 4.3 SoundCloud 与 Lucida 解析下载服务（仅用户主动解析/下载时）

| 域名 / 主机 | 涉及源码类 | 发送数据与用途 |
| --- | --- | --- |
| `https://soundcloud.com`、`m.soundcloud.com`、`on.soundcloud.com`、`api-v2.soundcloud.com`、`a-v2.sndcdn.com`、`i1.sndcdn.com`–`i4.sndcdn.com` | `SoundCloudApiClient`、`SoundCloudSetClient`、`SoundCloudCoverClient`、`CouiDownloadPage` | 解析用户粘贴的 SoundCloud 单曲/歌单链接与公开元数据、抓取母带/高分辨率封面，以及在 Lucida 不可用且经用户同意时回落直连公开音频流。 |
| `https://lucida.to`、`https://lucida.su` 及动态子节点 `https://<server>.lucida.to` / `https://<server>.lucida.su` | `LucidaClient`、`CronetHttp`、`LucidaBrowser` | 仅当用户主动解析或下载 SoundCloud 音源时，提交目标曲目链接与格式参数以获取转码音频文件；遇到人机校验时在应用内 `WebView` 中打开对应站点完成挑战。 |

### 4.4 应用内更新检查服务

| 域名 / 主机 | 涉及源码类 | 发送数据与用途 |
| --- | --- | --- |
| `https://api.github.com/repos/rhoele/Tune-Wikite-Android/releases/latest`（及下载跳转目标如 `objects.githubusercontent.com`） | `UpdateChecker`、`UpdateSheet` | 启动时每日至多一次静默检查或用户手动点击「检查更新」时请求公开仓库最新 Release 元数据；仅发送 `User-Agent: TuneWikite-Android`，不上传任何账号或设备标识。 |

### 4.5 可选自建 FCM 推送服务（默认禁用）

| 域名 / 主机 | 涉及源码类 | 启用条件与发送数据 |
| --- | --- | --- |
| Google Firebase Cloud Messaging（通过 `firebase-messaging` SDK）及开发者自行配置的 `FCM_SERVER_BASE_URL`（`/api/fcm/register`、`/api/fcm/unregister`） | `FcmManager`、`FcmTokenUploader`、`FcmMessagingService` | **默认构建完全禁用**：仅当从源码构建时显式传入 `-PENABLE_FCM=true`、提供 `FCM_SERVER_BASE_URL`（release 构建强制 `https://`）且存在 `app/google-services.json` 时启用。启用后仅向自建服务发送 `token`、`platform`（`android`）、`deviceId`（本地随机 UUID）、`appVersion` 与可选 `userId`，**绝不发送登录 Cookie 或密码**。 |
