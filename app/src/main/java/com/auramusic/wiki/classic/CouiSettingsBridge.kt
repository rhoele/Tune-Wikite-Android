package com.auramusic.wiki.classic

import android.app.Activity
import android.content.Context

/**
 * 供 `com.auramusic.wiki.classic.coui` 包复用包内私有共享能力（版本查询与手动检查更新），
 * 不复制任何业务实现，也不改动原版类可见性。
 */
object CouiSettingsBridge {
    fun currentVersion(context: Context): String = UpdateChecker.currentVersion(context)

    fun checkUpdateManually(activity: Activity, onDone: () -> Unit) {
        UpdateSheet.checkManually(activity, onDone)
    }

    /** 后台统计下载与存储摘要并执行自动清理检查（与原版 SettingsActivity 逻辑完全一致）。 */
    fun loadDownloadSummaryAndAutoClean(context: Context): String {
        DownloadStore.maybeAutoClean(context)
        val coverBytes = DownloadStore.sizeOf(context, DownloadStore.KIND_COVER)
        val audioBytes = DownloadStore.sizeOf(context, DownloadStore.KIND_AUDIO)
        val covers = DownloadStore.countFiles(DownloadStore.dir(context, DownloadStore.KIND_COVER))
        val tracks = DownloadStore.countFiles(DownloadStore.dir(context, DownloadStore.KIND_AUDIO))
        return context.getString(
            R.string.settings_summary_download,
            DownloadStore.formatSize(coverBytes + audioBytes),
            covers,
            tracks,
        )
    }

    /** COUI 侧只读未读审核消息模型，桥接包内私有 `AuditInbox.Entry`。 */
    data class InboxItem(
        val key: String,
        val name: String,
        val artist: String,
        val status: Int,
        val time: Long,
        val type: Int,
    )

    val rejectCategoryOther: Int
        get() = RejectArchive.CAT_OTHER

    fun checkUpdateSilently(activity: Activity) {
        UpdateSheet.checkSilently(activity)
    }

    fun maybeAutoCleanDownloads(context: Context) {
        DownloadStore.maybeAutoClean(context)
    }

    fun checkAuditNow(context: Context) {
        AuditPollingService.checkNow(context)
    }

    /** 注册未读收件箱监听，返回注销回调。 */
    fun addInboxListener(onChanged: () -> Unit): () -> Unit {
        val listener = AuditInbox.Listener { onChanged() }
        AuditInbox.addListener(listener)
        return { AuditInbox.removeListener(listener) }
    }

    fun inboxEntries(context: Context): List<InboxItem> =
        AuditInbox.entries(context).map { entry ->
            InboxItem(
                key = entry.key.orEmpty(),
                name = entry.name.orEmpty(),
                artist = entry.artist.orEmpty(),
                status = entry.status,
                time = entry.time,
                type = entry.type,
            )
        }

    fun markInboxRead(context: Context, key: String) {
        AuditInbox.markRead(context, key)
    }

    fun markAllInboxRead(context: Context) {
        AuditInbox.markAllRead(context)
    }

    /** 读取未通过原因归档摘要（与原版 SettingsActivity 逻辑完全一致）。 */
    fun rejectReasonsSummary(context: Context): String {
        val count = RejectArchive.entries(context).size
        return if (count == 0) {
            context.getString(R.string.settings_reject_reasons_desc)
        } else {
            context.getString(
                R.string.settings_reject_reasons_count,
                count,
                RejectArchive.groups(context).size,
            )
        }
    }
}
