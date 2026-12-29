package com.auramusic.wiki.classic

import android.content.Intent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.auramusic.wiki.classic.coui.CouiActivity
import com.auramusic.wiki.classic.coui.CouiPage
import com.auramusic.wiki.classic.coui.CouiSettingsAdaptivePage
import com.auramusic.wiki.classic.coui.CouiRowVectorIcon
import com.auramusic.wiki.classic.coui.CouiSemanticIcons
import com.auramusic.wiki.classic.coui.isWideWindow
import com.auramusic.wiki.classic.coui.panelBlur
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.BasicComponentDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.SnackbarHostState
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.blur.MaterialBlurDefaults
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.layout.DialogDefaults
import io.github.suqi8.coui.kmp.overlay.OverlayDialog
import io.github.suqi8.coui.kmp.preference.ArrowPreference
import io.github.suqi8.coui.kmp.preference.PreferenceCategory
import io.github.suqi8.coui.kmp.preference.SliderPreference
import io.github.suqi8.coui.kmp.preference.SwitchPreference
import io.github.suqi8.coui.kmp.theme.COUITheme
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 设置二级页：下载与存储（COUI）。
 *
 * 与 `DownloadSettingsActivity` 读写同一份 `DownloadStore` / SAF 授权；
 * 统计、目录、清理与自动清理阈值全部复用既有业务层。
 */
class CouiDownloadSettingsActivity : CouiActivity() {

    private var pendingKind = DownloadStore.KIND_COVER
    private var resumeTick by mutableIntStateOf(0)

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            DownloadStore.setCustomTree(this, pendingKind, uri)
            resumeTick++
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
        DownloadStore.maybeAutoClean(this)
    }

    @Composable
    override fun Content() {
        CouiDownloadSettingsScreen(
            tick = resumeTick,
            onPickCover = {
                pendingKind = DownloadStore.KIND_COVER
                picker.launch(null)
            },
            onPickAudio = {
                pendingKind = DownloadStore.KIND_AUDIO
                picker.launch(null)
            },
            onOpenAudioManager = { startActivity(Intent(this, CouiAudioManagerActivity::class.java)) },
            onBack = { finish() },
        )
    }
}

@Composable
private fun CouiDownloadSettingsScreen(
    tick: Int,
    onPickCover: () -> Unit,
    onPickAudio: () -> Unit,
    onOpenAudioManager: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val colors = COUITheme.colorScheme
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var coverDir by remember(tick) { mutableStateOf(DownloadStore.displayDir(context, DownloadStore.KIND_COVER)) }
    var audioDir by remember(tick) { mutableStateOf(DownloadStore.displayDir(context, DownloadStore.KIND_AUDIO)) }
    var thresholdMb by remember(tick) { mutableIntStateOf(DownloadStore.autoCleanThresholdMb(context)) }
    var days by remember(tick) { mutableIntStateOf(DownloadStore.autoCleanDays(context)) }
    var coverBytes by remember { mutableLongStateOf(0L) }
    var audioBytes by remember { mutableLongStateOf(0L) }
    var coverCount by remember { mutableIntStateOf(0) }
    var audioCount by remember { mutableIntStateOf(0) }
    var refresh by remember { mutableIntStateOf(0) }

    LaunchedEffect(tick, refresh) {
        val stats = withContext(Dispatchers.IO) {
            Stats(
                DownloadStore.sizeOf(context, DownloadStore.KIND_COVER),
                DownloadStore.sizeOf(context, DownloadStore.KIND_AUDIO),
                DownloadStore.countFiles(DownloadStore.dir(context, DownloadStore.KIND_COVER)),
                DownloadStore.countFiles(DownloadStore.dir(context, DownloadStore.KIND_AUDIO)),
            )
        }
        coverBytes = stats.coverBytes
        audioBytes = stats.audioBytes
        coverCount = stats.coverCount
        audioCount = stats.audioCount
        coverDir = DownloadStore.displayDir(context, DownloadStore.KIND_COVER)
        audioDir = DownloadStore.displayDir(context, DownloadStore.KIND_AUDIO)
    }

    var pendingDelete by remember { mutableStateOf<Int?>(null) }

    CouiSettingsAdaptivePage(
        title = stringResource(R.string.download_settings_title),
        onBack = onBack,
        snackbarHostState = snackbarHostState,
        overlays = {
            val blur = panelBlur(MaterialBlurDefaults::dialog)
            OverlayDialog(
                show = pendingDelete != null,
                title = stringResource(
                    if (pendingDelete == DownloadStore.KIND_COVER) R.string.download_delete_covers
                    else R.string.download_delete_audio,
                ),
                summary = stringResource(
                    if (pendingDelete == DownloadStore.KIND_COVER) R.string.download_delete_covers_confirm
                    else R.string.download_delete_audio_confirm,
                ),
                backgroundModifier = blur?.backgroundModifier ?: Modifier,
                backgroundColor = blur?.backgroundColor ?: DialogDefaults.backgroundColor(),
                materialStroke = blur != null,
                onDismissRequest = { pendingDelete = null },
                content = {
                    DialogButtonBar(
                        negative = DialogButtonBarAction(
                            text = stringResource(R.string.au_action_cancel),
                            onClick = { pendingDelete = null },
                        ),
                        positive = null,
                        neutral = DialogButtonBarAction(
                            text = stringResource(R.string.download_delete_action),
                            onClick = {
                                val kind = pendingDelete
                                pendingDelete = null
                                if (kind != null) {
                                    coroutineScope.launch {
                                        withContext(Dispatchers.IO) { DownloadStore.deleteAll(context, kind) }
                                        refresh++
                                        snackbarHostState.showSnackbar(context.getString(R.string.download_deleted))
                                    }
                                }
                            },
                        ),
                    )
                },
            )
        },
        leftContent = {
        item(key = "dl_usage") {
            PreferenceCategory(title = stringResource(R.string.download_usage_title))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                CardListGroup {
                    item {
                        BasicComponent(
                            title = stringResource(R.string.download_stat_covers),
                            summary = stringResource(R.string.download_stat_files, coverCount),
                            startAction = { CouiRowVectorIcon(CouiSemanticIcons.Image, colors.violet) },
                            endActions = {
                                Text(
                                    text = DownloadStore.formatSize(coverBytes),
                                    style = COUITheme.textStyles.bodyM,
                                    color = colors.labelSecondary,
                                )
                            },
                        )
                    }
                    item {
                        BasicComponent(
                            title = stringResource(R.string.download_stat_audio),
                            summary = stringResource(R.string.download_stat_files, audioCount),
                            startAction = { DownloadRowIcon(CouiSemanticIcons.AudioFileRes, colors.blue) },
                            endActions = {
                                Text(
                                    text = DownloadStore.formatSize(audioBytes),
                                    style = COUITheme.textStyles.bodyM,
                                    color = colors.labelSecondary,
                                )
                            },
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.download_note),
                    style = COUITheme.textStyles.bodyS,
                    color = colors.labelTertiary,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }

        item(key = "dl_location") {
            PreferenceCategory(title = stringResource(R.string.download_section_location))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                CardListGroup {
                    item {
                        ArrowPreference(
                            title = stringResource(R.string.download_cover_dir),
                            summary = coverDir,
                            startAction = { CouiRowVectorIcon(CouiSemanticIcons.CoverPhotos, colors.orange) },
                            onClick = onPickCover,
                        )
                    }
                    item {
                        ArrowPreference(
                            title = stringResource(R.string.download_audio_dir),
                            summary = audioDir,
                            startAction = { CouiRowVectorIcon(CouiSemanticIcons.Folder, colors.azure) },
                            onClick = onPickAudio,
                        )
                    }
                }
            }
        }

        },
        rightContent = {
        item(key = "dl_clean") {
            PreferenceCategory(title = stringResource(R.string.download_section_clean))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                CardListGroup {
                    item {
                        BasicComponent(
                            title = stringResource(R.string.download_delete_covers),
                            titleColor = BasicComponentDefaults.titleColor(color = colors.error),
                            summary = stringResource(
                                R.string.download_delete_covers_summary,
                                DownloadStore.formatSize(coverBytes),
                            ),
                            startAction = { CouiRowVectorIcon(CouiSemanticIcons.Delete, colors.error) },
                            onClick = { pendingDelete = DownloadStore.KIND_COVER },
                        )
                    }
                    item {
                        BasicComponent(
                            title = stringResource(R.string.download_delete_audio),
                            titleColor = BasicComponentDefaults.titleColor(color = colors.error),
                            summary = stringResource(
                                R.string.download_delete_audio_summary,
                                DownloadStore.formatSize(audioBytes),
                            ),
                            startAction = { CouiRowVectorIcon(CouiSemanticIcons.Clear, colors.error) },
                            onClick = { pendingDelete = DownloadStore.KIND_AUDIO },
                        )
                    }
                }
            }
        }

        item(key = "dl_auto") {
            PreferenceCategory(title = stringResource(R.string.download_section_auto_clean))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                CardListGroup {
                    item {
                        SwitchPreference(
                            checked = thresholdMb > 0,
                            onCheckedChange = { checked ->
                                DownloadStore.setAutoCleanThresholdEnabled(context, checked)
                                thresholdMb = DownloadStore.autoCleanThresholdMb(context)
                                if (checked) {
                                    DownloadStore.maybeAutoClean(context)
                                    refresh++
                                }
                            },
                            title = stringResource(R.string.download_auto_threshold),
                            summary = stringResource(R.string.download_auto_threshold_coui_desc),
                            startAction = { CouiRowVectorIcon(CouiSemanticIcons.Filter, colors.green) },
                            endActions = {
                                Text(
                                    text = thresholdLabel(thresholdMb),
                                    style = COUITheme.textStyles.bodyM,
                                    color = if (thresholdMb > 0) colors.primary else colors.labelTertiary,
                                )
                            },
                        )
                    }
                    if (thresholdMb > 0) {
                        item {
                            SliderPreference(
                                value = (if (thresholdMb in 512..10240) thresholdMb else 2048) / 1024f,
                                onValueChange = { gb ->
                                    DownloadStore.setAutoCleanThresholdMb(context, Math.round(gb * 1024))
                                    thresholdMb = DownloadStore.autoCleanThresholdMb(context)
                                },
                                onValueChangeFinished = {
                                    DownloadStore.maybeAutoClean(context)
                                    refresh++
                                },
                                title = stringResource(R.string.download_auto_threshold_slider_title),
                                valueText = thresholdLabel(thresholdMb),
                                valueRange = 0.5f..10f,
                                steps = 18,
                            )
                        }
                    }
                    item {
                        SwitchPreference(
                            checked = days > 0,
                            onCheckedChange = { checked ->
                                DownloadStore.setAutoCleanDaysEnabled(context, checked)
                                days = DownloadStore.autoCleanDays(context)
                                if (checked) {
                                    DownloadStore.maybeAutoClean(context)
                                    refresh++
                                }
                            },
                            title = stringResource(R.string.download_auto_days),
                            summary = stringResource(R.string.download_auto_days_coui_desc),
                            startAction = { CouiRowVectorIcon(CouiSemanticIcons.Recent, colors.cyan) },
                            endActions = {
                                Text(
                                    text = periodLabel(days),
                                    style = COUITheme.textStyles.bodyM,
                                    color = if (days > 0) colors.primary else colors.labelTertiary,
                                )
                            },
                        )
                    }
                    if (days > 0) {
                        item {
                            SliderPreference(
                                value = (if (days in 1..90) days else 7).toFloat(),
                                onValueChange = { value ->
                                    DownloadStore.setAutoCleanDays(context, Math.round(value))
                                    days = DownloadStore.autoCleanDays(context)
                                },
                                onValueChangeFinished = {
                                    DownloadStore.maybeAutoClean(context)
                                    refresh++
                                },
                                title = stringResource(R.string.download_auto_days_slider_title),
                                valueText = periodLabel(days),
                                valueRange = 1f..90f,
                                steps = 88,
                            )
                        }
                    }
                }
            }
        }

        item(key = "dl_audio") {
            PreferenceCategory(title = stringResource(R.string.download_section_audio))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                CardListGroup {
                    item {
                        ArrowPreference(
                            title = stringResource(R.string.download_audio_manager),
                            summary = stringResource(
                                R.string.download_audio_manager_summary,
                                audioCount,
                                DownloadStore.formatSize(audioBytes),
                            ),
                            startAction = { CouiRowVectorIcon(CouiSemanticIcons.MoveFile, colors.primary) },
                            onClick = onOpenAudioManager,
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.download_audio_manager_desc),
                    style = COUITheme.textStyles.bodyS,
                    color = colors.labelTertiary,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
        },
    )
}

private class Stats(
    val coverBytes: Long,
    val audioBytes: Long,
    val coverCount: Int,
    val audioCount: Int,
)

@Composable
private fun DownloadRowIcon(resId: Int, tint: Color) {
    Icon(
        painter = painterResource(resId),
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(24.dp),
    )
}

@Composable
private fun thresholdLabel(mb: Int): String {
    if (mb <= 0) return stringResource(R.string.download_auto_off)
    if (mb < 1024) return "$mb MB"
    val gb = mb / 1024f
    val value = if (gb == gb.toLong().toFloat()) {
        gb.toLong().toString()
    } else {
        String.format(Locale.US, "%.1f", gb)
    }
    return "$value GB"
}

@Composable
private fun periodLabel(days: Int): String {
    return if (days <= 0) {
        stringResource(R.string.download_auto_off)
    } else {
        stringResource(R.string.download_auto_days_value, days)
    }
}
