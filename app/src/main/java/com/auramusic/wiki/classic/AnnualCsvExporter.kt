package com.auramusic.wiki.classic

import android.content.Context
import android.net.Uri
import java.io.BufferedWriter
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 年度贡献明细隐私安全 CSV 导出器（Phase 2 / F 项）。
 *
 * 安全与工程约束：
 * 1. **隐私白名单**：仅导出 `提交时间 / 贡献类型 / 作品名称 / 艺人名称 / 当前审核状态 / 云贝奖励`，
 *    绝不导出 Cookie、userId、nickname、serverId 或驳回隐私文本；
 * 2. **防表格公式注入**：以 `=`、`+`、`-`、`@`、`\t`、`\r` 开头的文本单元格前置单引号 `'`；
 * 3. **Excel / WPS 兼容**：写入 UTF-8 BOM (`\uFEFF`) + CRLF 换行 + RFC-4180 双引号转义；
 * 4. **大数据量低内存**：全程流式写入 [BufferedWriter]，不一次性在内存中拼接巨型字符串；
 * 5. **零额外存储权限**：通过 SAF `CreateDocument("text/csv")` 写入用户选定 URI。
 */
object AnnualCsvExporter {

    private val TIME_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT)

    fun suggestedFileName(year: Int): String =
        "TuneWikite_CloudEditor_${year}_contributions.csv"

    /** 将年度贡献明细流式写入指定 SAF URI（必须在后台 IO 线程调用）。 */
    fun exportToUri(
        context: Context,
        details: AnnualReportDetails,
        destination: Uri,
    ): Int {
        val stream = context.contentResolver.openOutputStream(destination)
            ?: throw IllegalStateException("无法打开目标 CSV 输出流")
        return stream.use { out ->
            writeCsv(out, details.contributions, details.zoneId)
        }
    }

    /** 纯流式 CSV 写入实现（无 Android Context 依赖，便于 JVM 单元测试）。 */
    fun writeCsv(
        output: OutputStream,
        items: List<AnnualContributionLite>,
        zoneIdStr: String,
    ): Int {
        val zone = runCatching { ZoneId.of(zoneIdStr) }.getOrDefault(ZoneId.systemDefault())
        val writer = BufferedWriter(OutputStreamWriter(output, StandardCharsets.UTF_8))
        // UTF-8 BOM，确保 Excel / WPS 打开中文表头与曲名不乱码
        writer.write('\uFEFF'.code)
        writer.write("提交时间 (${sanitizeZone(zone.id)}),贡献类型,作品名称,艺人名称,当前审核状态,云贝奖励\r\n")

        var count = 0
        for (item in items) {
            val timeStr = if (item.createTime > 0L) {
                Instant.ofEpochMilli(item.createTime).atZone(zone).format(TIME_FORMATTER)
            } else {
                ""
            }
            val typeStr = AnnualReportAggregator.typeDisplayName(item.type)
            val statusStr = AnnualReportAggregator.statusDisplayName(item.status)
            val yunbeiStr = item.yunbeiNum.coerceAtLeast(0).toString()

            writer.write(csvCell(timeStr))
            writer.write(",")
            writer.write(csvCell(typeStr))
            writer.write(",")
            writer.write(csvCell(item.name))
            writer.write(",")
            writer.write(csvCell(item.artistName))
            writer.write(",")
            writer.write(csvCell(statusStr))
            writer.write(",")
            writer.write(yunbeiStr)
            writer.write("\r\n")
            count++
        }
        writer.flush()
        return count
    }

    /** RFC-4180 单元格转义 + 公式注入消毒。 */
    internal fun csvCell(raw: String?): String {
        val cleaned = (raw ?: "").replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ')
        val neutralized = if (cleaned.isNotEmpty() && isFormulaTrigger(cleaned[0])) {
            "'$cleaned"
        } else {
            cleaned
        }
        val needsQuotes = neutralized.indexOfAny(charArrayOf(',', '"', '\n', '\r')) >= 0
        if (!needsQuotes) return neutralized
        return "\"" + neutralized.replace("\"", "\"\"") + "\""
    }

    private fun isFormulaTrigger(ch: Char): Boolean =
        ch == '=' || ch == '+' || ch == '-' || ch == '@' || ch == '\t' || ch == '\r'

    private fun sanitizeZone(zoneId: String): String =
        zoneId.replace(',', ' ').replace('"', ' ')
}
