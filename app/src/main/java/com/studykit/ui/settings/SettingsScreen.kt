package com.studykit.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.studykit.BuildConfig
import com.studykit.R
import com.studykit.StudyKitApp
import com.studykit.data.AppSettings
import com.studykit.data.GlassLevel
import com.studykit.data.ThemeMode
import com.studykit.data.memory.ExamEntry
import com.studykit.data.memory.ReviewStrictness
import com.studykit.optimize.SynthLog
import com.studykit.ui.components.AppButton
import com.studykit.ui.components.AppButtonTone
import com.studykit.ui.components.AppCard
import com.studykit.ui.components.AppPill
import com.studykit.ui.components.AppTextField
import com.studykit.ui.components.ConfirmDialog
import com.studykit.modelpack.ModelPackCopy
import com.studykit.ui.components.SectionHeader
import com.studykit.ui.optimize.CalibrateViewModel
import com.studykit.ui.optimize.CalibrationCard
import com.studykit.ui.study.semanticInterleaveHint
import com.studykit.ui.theme.AppTheme
import com.studykit.util.backup.StorageStats
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import com.studykit.ui.onboarding.TutorialScreen
import com.studykit.data.UpdateChecker
import com.studykit.data.Disclaimer
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember

/**
 * 文本格的防抖写入：昵称/目标/考试日都是「逐字改」的输入框，
 * 每键一次就是一次**整表 upsert**（`SettingsRepository.save` 写全部键），
 * 打到「张三」会先把「张」落库。收 450ms 静默再写：仍然是「改完就存」，页面没有保存按钮，
 * 但也不会把中间态写进库（万一这一屏被划走，最后一格已经存过了）。
 */
private const val DebounceMs = 450L

/** 一次性提示在屏幕上的停留时长，到点调 `consumeMessage()` */
private const val MessageTtlMs = 5_000L

private val ThemeChoices = listOf(
    ThemeMode.SYSTEM to "跟随系统",
    ThemeMode.LIGHT to "浅色",
    ThemeMode.DARK to "深色",
)

private val GlassChoices = listOf(
    GlassLevel.OFF to "关闭",
    GlassLevel.SOFT to "柔和",
    GlassLevel.STRONG to "浓郁",
)

/** 复习严格度。四格而不是滑条：这一项的语义是分档的，"自动"和三个固定档不在同一根轴上 */
private val StrictnessChoices = listOf(
    ReviewStrictness.AUTO to "自动",
    ReviewStrictness.RELAXED to "宽松",
    ReviewStrictness.STANDARD to "标准",
    ReviewStrictness.STRICT to "严格",
)

/** 「一天」开始的候选小时。5 格短标签，一行放得下 */
private val BoundaryChoices = listOf(
    0 to "00 点",
    2 to "02 点",
    3 to "03 点",
    4 to "04 点",
    5 to "05 点",
)

/** 打卡时段预设。索引与 `SettingsViewModel.setCheckInWindow` 一一对应 */
private val WindowChoices = listOf(0 to "不限", 1 to "08–22", 2 to "07–23", 3 to "09–24")

/** 由当前设置反推选中的预设档（手改备份出现自定义窗口时四档都不选中，可接受） */
private fun currentWindowPreset(s: AppSettings): Int = when {
    !s.restrictCheckIn -> 0
    s.restrictStartMin == 8 * 60 && s.restrictEndMin == 22 * 60 -> 1
    s.restrictStartMin == 7 * 60 && s.restrictEndMin == 23 * 60 -> 2
    s.restrictStartMin == 9 * 60 && s.restrictEndMin == 24 * 60 -> 3
    else -> -1
}

/** 提醒周期的常用档。WorkManager 的周期任务按小时粗粒度，1..72 的自由值靠备份恢复才会出现 */
private val ReminderPresets = listOf(2, 4, 6, 12, 24)

/**
 * 排期内核二选一。id 即 [AppSettings.KERNEL_IDS] 白名单里的两项，UI 只画这两项 ——
 * 白名单外的值既进不了这一排磁贴，也过不了 [AppSettings.fromMap] 的收口（口径同一处）。
 * 公开是为了渲染守卫能断言「画的就是白名单这一组」（见 SettingsBehaviorRenderTest）。
 */
val KernelChoices = listOf(
    "FSRS" to "FSRS 新内核",
    "HALF_LIFE" to "半衰期旧内核",
)

/** 两颗新开关的测试标签：渲染守卫靠它精确命中开关本体（标题不是点击目标，磁贴是单选不是开关） */
const val SwitchConfidenceTag = "settings_switch_confidence"
const val SwitchInterleavingTag = "settings_switch_interleaving"

/**
 * 「相似题打散」那一格（v3.0-C Task 6，题面层交错）的测试标签。同一姿势：渲染守卫只认这个 tag
 * 命中开关本体（见 [SettingsSemanticRowRenderTest]），标题不是点击目标。
 */
const val SwitchSemanticTag = "settings_switch_semantic"

/**
 * 设置页（v2.2 T7）：三段同页滚动 —— 外观与动效 / 档案与目标 / 数据管理。
 *
 * 路由与顶栏齿轮入口在 `AppNav` / `StudyHomeScreen` 那一侧接（本页只暴露
 * `SettingsScreen(viewModel, onBack)` 这一个入口），玻璃材质本身在 `ui/material/Glass.kt`。
 *
 * ## 这个页面守的几条纪律
 *
 * - **根 Column 只有 `fillMaxSize + verticalScroll + padding(pageH)`，一处 insets 都不碰。**
 *   `AppNav` 根 Scaffold 的 `innerPadding` 是全仓唯一的键盘/系统栏消费者，这里再补一枚
 *   `.imePadding()` 就是两份键盘高度 —— 表单页会直接塌成一条（真机踩过，波 4）。
 * - 颜色与文字只取 `AppTheme.colors/texts`；间距圆角只取 `AppTheme.space/radius/size/elevation`。
 * - 品牌色（accent/success/gold/warning）只做填充、描边、色点；**文字与图标一律同族 `*Ink`**。
 *   磁贴选中态是实底容器 → `accentInk` 底 + `onAccent` 字（与 [AppButton] 同一套）。
 * - 每格改动立即写库，全页没有「保存」按钮；文本格按 [DebounceMs] 静默后写（见其注释）。
 * - 考试不走 `@ExperimentalMaterial3Api` 的 DatePicker：清单每行仍是 `yyyy-MM-dd` 文本 + 防抖 +
 *   逐格错误串（与旧「考试日」格同一形状），非法时在本格下面给一行 `warningInk` 的原因。
 *   任何一次清单编辑都把旧键 `examEpochDay` 清零 —— 不清，删光清单后旧键合成的那一场会立刻复活，
 *   界面写着"没设考试"而排期仍被它拖紧（`SettingsViewModel.writeExams`）。
 * - 导出/恢复走 SAF（`CreateDocument("application/zip")` / `OpenDocument`），
 *   恢复前必经过一次二次确认；`busy` 为真时两个入口都禁用。
 */
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
) {
    val colors = AppTheme.colors
    val texts = AppTheme.texts
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val stats by viewModel.stats.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()

    // 校准（v2.9 T12）：编排 ViewModel 靠 Factory 从容器装配；快照/评分条数走 SettingsViewModel 两条流。
    val calibrateVm: CalibrateViewModel = viewModel(
        factory = CalibrateViewModel.Companion.Factory(context.applicationContext as android.app.Application),
    )
    val calibrateState by calibrateVm.ui.collectAsStateWithLifecycle()
    val paramSnapshots by viewModel.paramSnapshots.collectAsStateWithLifecycle()
    val reviewRatingCount by viewModel.reviewRatingCount.collectAsStateWithLifecycle()
    val calibrateScope = rememberCoroutineScope()

    // 关于与支持：两个只读弹层的开关 + 手动检查更新的临时状态
    var showTutorial by rememberSaveable { mutableStateOf(false) }
    var showDisclaimer by rememberSaveable { mutableStateOf(false) }
    var checkingUpdate by remember { mutableStateOf(false) }
    var updateNote by remember { mutableStateOf<String?>(null) }
    val aboutScope = rememberCoroutineScope()
    val appVersion = BuildConfig.VERSION_NAME
    val checkForUpdate: () -> Unit = {
        checkingUpdate = true
        aboutScope.launch {
            val r = withContext(Dispatchers.IO) { UpdateChecker.check(appVersion) }
            updateNote = when (r) {
                is UpdateChecker.UpdateCheck.UpToDate -> "已经是最新版。"
                is UpdateChecker.UpdateCheck.Newer -> "发现新版本 ${r.version}，启动时会要求更新。"
                // 手动检查失败也照实说，并且说清"这不影响使用"
                is UpdateChecker.UpdateCheck.Unknown -> "检查失败（${r.reason}），不影响使用。"
            }
            checkingUpdate = false
        }
    }

    // ── SAF：文件名带日期，用户自己挑落地位置 ──────────────────────
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { target -> if (target != null) viewModel.exportTo(target) }
    // 选完不直接恢复：先拿这个 state 存住 uri，让确认对话框过一遍
    var pendingRestore by rememberSaveable { mutableStateOf<Uri?>(null) }
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { source ->
        if (source != null) pendingRestore = source
    }

    // ── 昵称 ────────────────────────────────────────────────────
    var nicknameText by rememberSaveable { mutableStateOf("") }
    var nicknameEdited by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(settings.nickname, nicknameEdited) {
        // 用户没动过就跟着库里的值走（冷启动第一帧读到的是默认值，真值随后到）
        if (!nicknameEdited) nicknameText = settings.nickname
    }
    LaunchedEffect(nicknameText, nicknameEdited) {
        if (!nicknameEdited) return@LaunchedEffect
        delay(DebounceMs)
        if (nicknameText.trim() != settings.nickname) viewModel.setNickname(nicknameText)
    }

    // ── 每日目标词数 ─────────────────────────────────────────────
    var goalText by rememberSaveable { mutableStateOf("") }
    var goalEdited by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(settings.dailyWordGoal, goalEdited) {
        if (!goalEdited) goalText = settings.dailyWordGoal.toString()
    }
    val goalValue = goalText.toIntOrNull()
    val goalError = when {
        !goalEdited || goalText.isBlank() -> null
        goalValue == null -> "只能是整数"
        goalValue !in AppSettings.WORD_GOAL_RANGE ->
            "收在 ${AppSettings.WORD_GOAL_RANGE.first}–${AppSettings.WORD_GOAL_RANGE.last} 之间"
        else -> null
    }
    LaunchedEffect(goalText, goalEdited) {
        if (!goalEdited) return@LaunchedEffect
        delay(DebounceMs)
        val parsed = goalText.toIntOrNull()
        if (parsed != null && parsed in AppSettings.WORD_GOAL_RANGE && parsed != settings.dailyWordGoal) {
            viewModel.setDailyWordGoal(parsed)
        }
    }

    // ── 套卷限时（分钟）──────────────────────────────────────────
    // 考试日本身不再有一格 state：清单逐行各管各的文本（见 ExamRowBlock），这里只留套卷限时这一格。
    var mockLimitText by rememberSaveable { mutableStateOf("") }
    var mockLimitEdited by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(settings.examLimitMinutes, mockLimitEdited) {
        if (!mockLimitEdited) mockLimitText = settings.examLimitMinutes.toString()
    }
    val mockLimitValue = mockLimitText.toIntOrNull()
    val mockLimitError = when {
        !mockLimitEdited || mockLimitText.isBlank() -> null
        mockLimitValue == null -> "只能是整数"
        mockLimitValue !in AppSettings.EXAM_LIMIT_RANGE ->
            "收在 ${AppSettings.EXAM_LIMIT_RANGE.first}–${AppSettings.EXAM_LIMIT_RANGE.last} 之间"
        else -> null
    }
    LaunchedEffect(mockLimitText, mockLimitEdited) {
        if (!mockLimitEdited) return@LaunchedEffect
        delay(DebounceMs)
        val parsed = mockLimitText.toIntOrNull()
        if (parsed != null && parsed in AppSettings.EXAM_LIMIT_RANGE && parsed != settings.examLimitMinutes) {
            viewModel.setExamLimitMinutes(parsed)
        }
    }

    // 页根滚动状态提到外面，是为了下面那次「有提示就滚回页首」（见 LaunchedEffect(message)）
    val scrollState = rememberScrollState()

    LaunchedEffect(message) {
        if (message != null) {
            // 提示条画在页首，而导出/恢复这两格在页尾：不滚回顶部的话，用户点了按钮会以为没反应
            scrollState.animateScrollTo(0)
            delay(MessageTtlMs)
            viewModel.consumeMessage()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = AppTheme.space.pageH),
    ) {
        Spacer(modifier = Modifier.height(AppTheme.space.sm))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回",
                    tint = colors.accentInk,
                )
            }
            Spacer(modifier = Modifier.width(AppTheme.space.xs))
            Text(text = "设置", style = texts.pageTitle, modifier = Modifier.weight(1f))
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = colors.accent,
                    strokeWidth = 2.dp,
                )
            }
        }

        // task-7 D：应用内副标题；商店副标题用同一句，字符串资源只此一份（app_subtitle）。
        Text(
            text = stringResource(R.string.app_subtitle),
            style = texts.caption,
            color = colors.secondaryText,
            modifier = Modifier.padding(
                start = AppTheme.space.xl + AppTheme.space.xs,
                top = AppTheme.space.xs,
            ),
        )

        if (message != null) {
            Spacer(modifier = Modifier.height(AppTheme.space.sm))
            MessageBanner(text = message.orEmpty(), onDismiss = viewModel::consumeMessage)
        }

        // ── 一、外观与动效 ────────────────────────────────────────
        SectionHeader(title = "外观与动效", modifier = Modifier.padding(top = AppTheme.space.lg))
        Spacer(modifier = Modifier.height(AppTheme.space.md))
        AppCard(modifier = Modifier.fillMaxWidth()) {
            SettingBlock(
                title = "主题",
                hint = "整个 app 的配色当场换；选「跟随系统」时才跟手机的深色模式走。",
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(AppTheme.space.sm),
                    modifier = Modifier.selectableGroup(),
                ) {
                    ThemeChoices.forEach { (mode, label) ->
                        ChoiceTile(
                            label = label,
                            selected = settings.themeMode == mode,
                            onClick = { viewModel.setThemeMode(mode) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            HorizontalDivider(color = colors.divider)
            SettingBlock(
                title = "玻璃材质",
                hint = "只影响底栏、打卡弹层这类浮层的材质，卡面仍是暖纸实底；" +
                    "「柔和 → 浓郁」改的是高光的浓度，不是模糊半径。",
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(AppTheme.space.sm),
                    modifier = Modifier.selectableGroup(),
                ) {
                    GlassChoices.forEach { (level, label) ->
                        ChoiceTile(
                            label = label,
                            selected = settings.glass == level,
                            onClick = { viewModel.setGlass(level) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            HorizontalDivider(color = colors.divider)
            SettingBlock(
                title = "减弱动效",
                hint = "减弱动效：关闭彩带、错峰入场与按压缩放，不影响功能。",
                trailing = {
                    Switch(
                        checked = settings.reduceMotion,
                        onCheckedChange = { viewModel.setReduceMotion(it) },
                        colors = SwitchDefaults.colors(
                            // 滑块恒为卡面色：选中压在 accentInk 上、未选中压在 divider 轨道上，
                            // 两个主题都靠明度差分得出来（品牌色在这里是填充，不充当文字）
                            checkedTrackColor = colors.accentInk,
                            checkedBorderColor = colors.accentInk,
                            checkedThumbColor = colors.card,
                            uncheckedTrackColor = colors.divider,
                            uncheckedBorderColor = colors.divider,
                            uncheckedThumbColor = colors.card,
                        ),
                    )
                },
            )
        }

        // ── 二、档案与目标 ────────────────────────────────────────
        SectionHeader(title = "档案与目标", modifier = Modifier.padding(top = AppTheme.space.lg))
        Spacer(modifier = Modifier.height(AppTheme.space.md))
        AppCard(modifier = Modifier.fillMaxWidth()) {
            SettingBlock(
                title = "昵称",
                hint = "习惯周报分享文本的抬头用它；不填就走默认那句。",
            ) {
                AppTextField(
                    value = nicknameText,
                    onValueChange = {
                        nicknameText = it.take(AppSettings.NICKNAME_MAX)
                        nicknameEdited = true
                    },
                    placeholder = "例如：小考",
                )
                Spacer(modifier = Modifier.height(AppTheme.space.xs))
                Text(
                    text = "${nicknameText.length}/${AppSettings.NICKNAME_MAX}",
                    style = texts.caption,
                )
            }
            HorizontalDivider(color = colors.divider)
            SettingBlock(
                title = "每日目标词数",
                hint = "学习首页那圈今日进度按这个数算：今天新学满 N 个词即达标。",
                error = goalError,
            ) {
                AppTextField(
                    value = goalText,
                    onValueChange = { raw ->
                        // 只收数字并截到三位（上限 500），省掉「-1」「1e3」这类解析歧义
                        goalText = raw.filter { it.isDigit() }.take(3)
                        goalEdited = true
                    },
                    placeholder = "20",
                    keyboardType = KeyboardType.Number,
                    isError = goalError != null,
                )
            }
            HorizontalDivider(color = colors.divider)
            SettingBlock(
                title = "复习提醒间隔（小时）",
                hint = buildString {
                    append("约每 N 小时提醒一次复习；WorkManager 的周期任务只保证最小间隔，不承诺准点。")
                    if (settings.reminderEveryHours !in ReminderPresets) {
                        append("当前为每 ${settings.reminderEveryHours} 小时，仍按这个周期生效。")
                    }
                },
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(AppTheme.space.sm),
                    modifier = Modifier.selectableGroup(),
                ) {
                    ReminderPresets.forEach { hours ->
                        ChoiceTile(
                            label = "$hours",
                            selected = settings.reminderEveryHours == hours,
                            onClick = { viewModel.setReminderHours(hours) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            HorizontalDivider(color = colors.divider)
            SettingBlock(
                title = "考试清单",
                hint = buildString {
                    append("每一场只管它关联的学科，留空 = 全部学科；学习首页的倒计时与排期看最近的一场。")
                    if (settings.examList.isEmpty()) append("还没设考试，点下面「加一场考试」。")
                },
            ) {
                settings.examList.forEachIndexed { i, e ->
                    ExamRowBlock(
                        index = i,
                        entry = e,
                        onPatch = { next -> viewModel.replaceExam(i, next) },
                        onRemove = { viewModel.removeExam(i) },
                    )
                    Spacer(modifier = Modifier.height(AppTheme.space.sm))
                }
                AppButton(
                    text = "加一场考试",
                    secondary = true,
                    onClick = {
                        // 新场默认摆到 90 天后：默认窗口 30 天，先落在窗外 ——
                        // 刚点下「加一场」的那一刻不该就把全部排期拧紧张，日期由用户改成真要考的那天。
                        viewModel.addExam(
                            ExamEntry(
                                name = ExamEntry.DEFAULT_NAME,
                                epochDay = LocalDate.now().plusDays(90).toEpochDay(),
                            ),
                        )
                    },
                )
            }
            HorizontalDivider(color = colors.divider)
            SettingBlock(
                title = "套卷限时",
                hint = mockTimingHint(settings.examLimitMinutes, settings.examPauseCountsTime),
                error = mockLimitError,
            ) {
                AppTextField(
                    value = mockLimitText,
                    onValueChange = { raw ->
                        // 只收数字并截到三位（上限 600 分钟），与「每日目标词数」那一格同一手法
                        mockLimitText = raw.filter { it.isDigit() }.take(3)
                        mockLimitEdited = true
                    },
                    placeholder = "0",
                    keyboardType = KeyboardType.Number,
                    isError = mockLimitError != null,
                )
            }
            HorizontalDivider(color = colors.divider)
            SettingBlock(
                title = "暂停是否照常计时",
                hint = "选「照常」：暂停期间限时照扣，截止时刻不动；选「暂停不计」：截止时刻跟着暂停往后推。",
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(AppTheme.space.sm),
                    modifier = Modifier.selectableGroup(),
                ) {
                    ChoiceTile(
                        label = "照常计时",
                        selected = settings.examPauseCountsTime,
                        onClick = { viewModel.setExamPauseCountsTime(true) },
                        modifier = Modifier.weight(1f),
                    )
                    ChoiceTile(
                        label = "暂停不计",
                        selected = !settings.examPauseCountsTime,
                        onClick = { viewModel.setExamPauseCountsTime(false) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            HorizontalDivider(color = colors.divider)
            SettingBlock(
                title = "复习严格度",
                hint = buildString {
                    append("决定「预测还记得多少」时就把词送回来 —— 越严越早送回、复习次数越多；")
                    append("越松则让它多忘一会儿，那一次提取的加固效果反而更强。")
                    append(
                        when {
                            // v3.0-B T3 起固定档在考试的冲刺窗口里也会被抬向那场的冲刺值（只抬不压），
                            // 旧句「不随考试日变化」已经是假话，照实说。
                            settings.reviewStrictness != ReviewStrictness.AUTO ->
                                "当前为固定档；进了某场考试的冲刺窗口，目标保留率照样抬向那场的冲刺值，只抬不压。"
                            settings.examList.isNotEmpty() -> "当前跟随考试：哪科有考试临近，哪科越紧。"
                            else -> "当前为自动，但未填考试，按 90% 执行。"
                        },
                    )
                },
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(AppTheme.space.sm),
                    modifier = Modifier.selectableGroup(),
                ) {
                    StrictnessChoices.forEach { (level, label) ->
                        ChoiceTile(
                            label = label,
                            selected = settings.reviewStrictness == level,
                            onClick = { viewModel.setReviewStrictness(level) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            HorizontalDivider(color = colors.divider)
            SettingBlock(
                title = "先回忆再评分",
                hint = "卡片的答案还没露出来时，左右滑只帮你翻面、不算评分，卡下那排评分按钮也一起灰掉；" +
                    "翻过面之后就照旧直接滑。这样每次都先真的想一遍，比「看一眼就划走」牢固。" +
                    "关掉它，不翻面也能评价（与之前的版本一致）。",
                trailing = {
                    Switch(
                        checked = settings.recallBeforeGrade,
                        onCheckedChange = { viewModel.setRecallBeforeGrade(it) },
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = colors.accentInk,
                            checkedBorderColor = colors.accentInk,
                            checkedThumbColor = colors.card,
                            uncheckedTrackColor = colors.divider,
                            uncheckedBorderColor = colors.divider,
                            uncheckedThumbColor = colors.card,
                        ),
                    )
                },
            )
            HorizontalDivider(color = colors.divider)
            SettingBlock(
                title = "打卡规则",
                hint = "「一天」从几点开始：选 03 点，凌晨两点的打卡就记进前一天，熬夜不再断签。" +
                    "漏一天并不会毁掉习惯，所以补打卡也放开了（Lally 2010）。",
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(AppTheme.space.sm),
                    modifier = Modifier.selectableGroup(),
                ) {
                    BoundaryChoices.forEach { (hour, label) ->
                        ChoiceTile(
                            label = label,
                            selected = settings.dayBoundaryHour == hour,
                            onClick = { viewModel.setDayBoundaryHour(hour) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            HorizontalDivider(color = colors.divider)
            SettingBlock(
                title = "允许补打卡",
                hint = "过去 7 天内漏掉的日历格可以点进去补；补的会单独标识，不与当天打卡混算。",
                trailing = {
                    Switch(
                        checked = settings.makeupAllowed,
                        onCheckedChange = { viewModel.setMakeupAllowed(it) },
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = colors.accentInk,
                            checkedBorderColor = colors.accentInk,
                            checkedThumbColor = colors.card,
                            uncheckedTrackColor = colors.divider,
                            uncheckedBorderColor = colors.divider,
                            uncheckedThumbColor = colors.card,
                        ),
                    )
                },
            )
            HorizontalDivider(color = colors.divider)
            SettingBlock(
                title = "限制打卡时段",
                hint = "窗口外点「确认打卡」会被拦下并说明原因；补打卡不受窗口限制。",
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(AppTheme.space.sm),
                    modifier = Modifier.selectableGroup(),
                ) {
                    WindowChoices.forEach { (index, label) ->
                        ChoiceTile(
                            label = label,
                            selected = currentWindowPreset(settings) == index,
                            onClick = { viewModel.setCheckInWindow(index) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // ── 排期与练习：四件学习行为开关（内核二选一 / 先自评把握 / 学科交错 / 相似题打散），沿用既有分区插到档案节末尾 ──
        Spacer(modifier = Modifier.height(AppTheme.space.md))
        AppCard(modifier = Modifier.fillMaxWidth()) {
            SchedulePracticeSettings(
                settings = settings,
                onKernel = viewModel::setSchedulingKernel,
                onConfidence = viewModel::setConfidenceEnabled,
                onInterleaving = viewModel::setInterleavingEnabled,
                onSemanticInterleave = viewModel::setSemanticInterleaveEnabled,
            )
            HorizontalDivider(color = colors.divider)
            CalibrationCard(
                state = calibrateState,
                ratingCount = reviewRatingCount,
                snapshots = paramSnapshots,
                onCalibrate = {
                    viewModel.refreshCalibrationData()
                    calibrateVm.start(dryRun = false)
                },
                onAdopt = {
                    calibrateScope.launch {
                        calibrateVm.adopt()
                        viewModel.refreshCalibrationData()
                    }
                },
                onRestoreDefault = {
                    calibrateScope.launch {
                        calibrateVm.restoreDefault()
                        viewModel.refreshCalibrationData()
                    }
                },
                onExport = { snap ->
                    val clip = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    clip.setPrimaryClip(android.content.ClipData.newPlainText("param_snapshot", snap.params))
                },
            )
            // 仅 `-PseedSynth=true` 的本地构建：review_log 初值为空，一键灌合成数据把校准链路端到端跑通看报告。
            // 出现条件再叠一条 `reviewRatingCount == 0`：这张表 append-only、没有反悔路径，
            // 手抖点第二次会把同一份合成记录再铺一遍（1500 卡 ≈ 上万行），所以有记录了就收起入口。
            if (BuildConfig.SEED_SYNTH_LOG && reviewRatingCount == 0) {
                HorizontalDivider(color = colors.divider)
                AppButton(
                    text = "灌合成数据(1500卡)·仅本地构建",
                    onClick = {
                        calibrateScope.launch {
                            val dao =
                                (context.applicationContext as StudyKitApp).container.database.reviewLogDao()
                            withContext(Dispatchers.IO) { SynthLog.seedForDebug(dao) }
                            viewModel.refreshCalibrationData()
                        }
                    },
                    modifier = Modifier.testTag("debug_seed_synth_log"),
                )
            }
        }

        // ── 三、数据管理 ──────────────────────────────────────────
        SectionHeader(title = "数据管理", modifier = Modifier.padding(top = AppTheme.space.lg))
        Spacer(modifier = Modifier.height(AppTheme.space.md))
        AppCard(modifier = Modifier.fillMaxWidth()) {
            SettingBlock(
                title = "本机占用",
                hint = "这些数字只统计本机：删掉 app 或恢复一份备份，它们就会变。",
                trailing = {
                    TextButton(
                        onClick = { viewModel.refreshStats() },
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Text(text = "重新统计", color = colors.accentInk)
                    }
                },
            ) {
                StatsBody(stats = stats, context = context)
            }
            HorizontalDivider(color = colors.divider)
            SettingBlock(
                title = "导出备份",
                hint = "一个 zip：studykit.db + 错题图片 + 清单。系统自动备份与云备份已关闭，" +
                    "这份 zip 是你的词库与错题唯一的退路；换机也用它导出 / 恢复。",
            ) {
                AppButton(
                    text = if (busy) "正在读写备份…" else "选择一个位置导出 zip",
                    enabled = !busy,
                    onClick = { exportLauncher.launch("studykit-backup-${LocalDate.now()}.zip") },
                )
            }
            HorizontalDivider(color = colors.divider)
            SettingBlock(
                title = "从备份恢复",
                hint = "会覆盖当前全部学习数据与设置，并在成功后重启应用；" +
                    "备份文件与本机的表结构不一致时会拒绝并留下原因，不会恢复一半。",
            ) {
                AppButton(
                    text = "选一个备份文件恢复",
                    secondary = true,
                    tone = AppButtonTone.Warning,
                    enabled = !busy,
                    onClick = { openLauncher.launch(arrayOf("application/zip")) },
                )
            }
        }

        Spacer(modifier = Modifier.height(AppTheme.space.md))
        AppCard(modifier = Modifier.fillMaxWidth()) {
            SettingBlock(
                title = "恢复默认设置",
                hint = "只清设置这一张表：主题、玻璃、减弱动效、昵称、目标与考试清单全部回到默认，" +
                    "词库、错题、打卡一条不动。",
            ) {
                var showResetDialog by rememberSaveable { mutableStateOf(false) }
                AppButton(
                    text = "恢复默认设置",
                    secondary = true,
                    enabled = !busy,
                    onClick = { showResetDialog = true },
                )
                if (showResetDialog) {
                    ConfirmDialog(
                        title = "恢复默认设置？",
                        body = "设置这一张表会被清空（下次进来就是默认的外观与目标）。学习数据不受影响。",
                        confirmLabel = "清空设置",
                        danger = false,
                        onConfirm = {
                            showResetDialog = false
                            viewModel.resetSettings()
                        },
                        onDismiss = { showResetDialog = false },
                    )
                }
            }
            HorizontalDivider(color = colors.divider)
            SettingBlock(
                title = "清除学习数据",
                hint = "删除全部学习数据：单词、词库、题目、刷题记录、错题（含图片与重做历史）、习惯与打卡、" +
                    "自我契约、书目 / 摘录 / 书评 / 章节测试、复习事件流、参数快照、套卷记录、学习方案、" +
                    "OCR 校对记录、每日签到；本页的设置一条不动。不可撤销，请先导出备份。",
            ) {
                // 真机踩过：这一格原来是**单击直接清**的，走查时一次落在标题下方的误触就把
                // 1177 个词清空了。它是全页唯一不可撤销的动作，必须有二次确认，
                // 而且确认框的措辞要把"清掉哪些、留下哪些"说全（下面这段与 hint 同口径）。
                var showClearDialog by rememberSaveable { mutableStateOf(false) }
                AppButton(
                    text = "清除学习数据",
                    secondary = true,
                    tone = AppButtonTone.Warning,
                    enabled = !busy,
                    onClick = { showClearDialog = true },
                )
                if (showClearDialog) {
                    ConfirmDialog(
                        title = "清除全部学习数据？",
                        body = "单词、词库、题目、刷题记录、错题与它们的图片及重做历史、习惯与打卡、" +
                            "自我契约、书目 / 摘录 / 书评 / 章节测试、复习事件流、参数快照、套卷记录、" +
                            "学习方案、OCR 校对记录、每日签到" +
                            "会一起删掉，删了就找不回来；本页的设置一条不动。" +
                            "先点上面的「选择一个位置导出 zip」存一份，再回来清。",
                        confirmLabel = "清除学习数据",
                        danger = true,
                        onConfirm = {
                            showClearDialog = false
                            viewModel.clearBusinessData()
                        },
                        onDismiss = { showClearDialog = false },
                    )
                }
            }
            HorizontalDivider(color = colors.divider)
            SettingBlock(
                title = "诊断",
                hint = "词库下载的失败原因只记录上一条，供排查用；重新导入成功不会自动清掉它。",
            ) {
                val failed = settings.lastDictFailure.isNotBlank()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppTheme.space.sm),
                ) {
                    AppPill(
                        container = if (failed) colors.warningSoft else colors.successSoft,
                        ink = if (failed) colors.warningInk else colors.successInk,
                        label = if (failed) "有失败记录" else "暂无失败记录",
                        leadingDot = if (failed) colors.warning else colors.success,
                    )
                    Text(text = "v${BuildConfig.VERSION_NAME}", style = texts.caption)
                }
                Spacer(modifier = Modifier.height(AppTheme.space.sm))
                Text(
                    text = settings.lastDictFailure.ifBlank { "上次词库下载没有失败记录。" },
                    style = texts.caption.copy(color = if (failed) colors.warningInk else colors.secondaryText),
                )
            }
        }

        SectionHeader(title = "OCR 模型", modifier = Modifier.padding(top = AppTheme.space.lg))
        OcrModelSection()

        if (BuildConfig.MODEL_PACK_UI) {
            SectionHeader(title = ModelPackCopy.sectionTitle(), modifier = Modifier.padding(top = AppTheme.space.lg))
            ModelPackSettingsEntry()
        }

        SectionHeader(title = "关于与支持", modifier = Modifier.padding(top = AppTheme.space.lg))

        SettingBlock(
            title = "源码仓库",
            hint = "StudyKit 是开源的。有 bug、想要功能、或者发现词库里有不该收录的内容，都可以去仓库提 issue。",
            trailing = {
                TextButton(onClick = {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Disclaimer.REPO_URL)))
                }) {
                    Text(text = "打开", style = texts.aux.copy(color = colors.accentInk))
                }
            },
        )

        SettingBlock(
            title = "使用教程",
            hint = "四个页签各能做什么、打卡与契约怎么用、数据存在哪 —— 一共五节，随时可回看。",
            trailing = {
                TextButton(onClick = { showTutorial = true }) {
                    Text(text = "查看", style = texts.aux.copy(color = colors.accentInk))
                }
            },
        )

        SettingBlock(
            title = "免责声明",
            hint = "首次启动时同意过的那一份。改了条款会重新征求一次同意。",
            trailing = {
                TextButton(onClick = { showDisclaimer = true }) {
                    Text(text = "查看", style = texts.aux.copy(color = colors.accentInk))
                }
            },
        )

        SettingBlock(
            title = "当前版本",
            hint = updateNote ?: "版本 $appVersion。检测到新版本会要求先更新再使用。",
            trailing = {
                TextButton(
                    onClick = { checkForUpdate() },
                    enabled = !checkingUpdate,
                ) {
                    Text(
                        text = if (checkingUpdate) "检查中…" else "检查更新",
                        style = texts.aux.copy(color = colors.accentInk),
                    )
                }
            },
        )

        SettingBlock(
            title = "排期算法来源",
            hint = "排期内核跑的是 FSRS-6，参数由自研 Rust 优化器 fsrsjni 在端侧拟合（纯端侧，记录不出设备）；" +
                "其公式思想有开源实现 py-fsrs（open-spaced-repetition/py-fsrs，MIT 许可）。" +
                "本应用按自己的口径重写，不声称与 Anki 结果相等。",
        )

        SettingBlock(
            title = "参考应用",
            hint = "部分功能的交互形态参考了「小计划」「作业帮」，只借功能形态，未使用它们的任何代码。",
        )

        Spacer(modifier = Modifier.height(AppTheme.space.xl))
    }

    // 恢复的二次确认：这是全页唯一会吃掉既有数据的路径，说狠话也要说清楚
    pendingRestore?.let { source ->
        ConfirmDialog(
            title = "从备份恢复？",
            body = "这会覆盖当前全部学习数据与设置，并在恢复完成后重启应用。" +
                "现在的词库、错题、打卡与书目都不会留下，只有更早的备份能救回来。",
            confirmLabel = "覆盖并重启",
            danger = true,
            onConfirm = {
                pendingRestore = null
                viewModel.restoreFrom(source)
            },
            onDismiss = { pendingRestore = null },
        )
    }

    // 教程与免责声明都用**全屏只读弹层**，不走导航路由：它们是"回看一遍"，
    // 不产生新状态，也就没必要在路由表里占两个位置。
    if (showTutorial) {
        FullScreenReader(title = "使用教程", onClose = { showTutorial = false }) { TutorialScreen() }
    }
    if (showDisclaimer) {
        FullScreenReader(title = "免责声明", onClose = { showDisclaimer = false }) {
            DisclaimerReader()
        }
    }
}

/**
 * 全屏只读阅读层：顶栏一枚「关闭」+ 可滚动正文。
 * `usePlatformDefaultWidth = false` 才有真正的全屏（默认宽度的 Dialog 会在两侧留缝）。
 */
@Composable
private fun FullScreenReader(
    title: String,
    onClose: () -> Unit,
    content: @Composable () -> Unit,
) {
    val colors = AppTheme.colors
    val texts = AppTheme.texts
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.background),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AppTheme.space.pageH, vertical = AppTheme.space.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = title, style = texts.pageTitle, modifier = Modifier.weight(1f))
                TextButton(onClick = onClose) {
                    Text(text = "关闭", style = texts.aux.copy(color = colors.accentInk))
                }
            }
            content()
        }
    }
}

/** 免责声明正文（只读，与首启那份同源） */
@Composable
private fun DisclaimerReader() {
    val texts = AppTheme.texts
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AppTheme.space.pageH),
    ) {
        Spacer(Modifier.height(AppTheme.space.sm))
        Disclaimer.paragraphs.forEach { p ->
            Text(text = p, style = texts.aux)
            Spacer(Modifier.height(AppTheme.space.md))
        }
        Text(text = Disclaimer.REPO_URL, style = texts.caption)
        Spacer(Modifier.height(AppTheme.space.lg))
    }
}

/** 一次性提示条：`accentSoft` 底 + `accentInk` 字（提示不分成败，故不借 success/warning 那两族）。 */
@Composable
private fun MessageBanner(text: String, onDismiss: () -> Unit) {
    val colors = AppTheme.colors
    val texts = AppTheme.texts
    Box(
        modifier = Modifier
            .fillMaxWidth()
            // 链首撑点击槽位，clip/background 在它下游 ⇒ 底色与圆角一分不变（终审 I9）
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(AppTheme.radius.sm))
            .background(colors.accentSoft)
            .clickable(onClick = onDismiss)
            .padding(horizontal = AppTheme.space.md, vertical = AppTheme.space.sm),
    ) {
        Text(text = text, style = texts.caption.copy(color = colors.accentInk))
    }
}

/**
 * 设置页「排期与练习」这一簇：①排期内核二选一、②先自评把握再评分、③交错练习（学科层）、
 * ④相似题打散（v3.0-C Task 6，题面层）。
 *
 * 抽成独立可组合，是为了渲染守卫能在 JVM 里把它真组合一次（同 [com.studykit.ui.habit.CheckInSheetRenderTest]
 * / [com.studykit.ui.study.RecallGateRenderTest] 先例：整页要 [SettingsViewModel]，背后是 Room，起不来）。
 * 主页面把它塞进「档案与目标」那一节的新卡片里；四行沿用既有 [SettingBlock] / [ChoiceTile] / Switch 写法，
 * 与文件里其余开关同一姿势。
 *
 * 四件的写回都只走各条既有开关的 [SettingsViewModel] 方法（整表 upsert），**不新增任何判定**：
 * 交错这里只是 [AppSettings.interleavingEnabled] 的镜像，真打散的判定仍只有 `QuestionOrdering.interleaveBySubject` 一处；
 * ④ 同理只是 [AppSettings.semanticInterleaveEnabled] 的镜像，题面层的判定只在
 * [com.studykit.ui.study.planQuestionQueue] 的 `semantic` 形参那一处 —— 读点已由 v3.0-C Task 7 接到组轮入口
 * （`StudyViewModel.startQuiz` / `startMixedQuiz`），这一格拨动改变的是**这一层的参与与否**：它不承诺"拨一下顺序
 * 就变"——那一轮里若没有一对够着阈值，题面层本来一步都不动，开与关逐格相同。
 * 而"连带决定缓冲池取数做不做"**只在单科那一轮成立**：那次取数走 `StudyViewModel.semanticPool`，只有 `startQuiz`
 * 调它，关着就返回空清单、连库都不查（`StudyQueueWiringTest.开语义层时才会多取一次候选池`）；综合练习那一轮压根
 * 不调它，缓冲池是从已经取回的合并序列里切的（`ordered.drop(QUIZ_SIZE)`），所以那一轮的取数次数与这一格无关
 * （`StudyQueueWiringTest.综合练习开着语义层也不额外查库`）。
 */
@Composable
fun SchedulePracticeSettings(
    settings: AppSettings,
    onKernel: (String) -> Unit,
    onConfidence: (Boolean) -> Unit,
    onInterleaving: (Boolean) -> Unit,
    onSemanticInterleave: (Boolean) -> Unit,
) {
    val colors = AppTheme.colors
    SettingBlock(
        title = "排期内核",
        hint = "背新词、评一次分之后，下一次复习由哪个遗忘模型排出来。默认 FSRS（间隔拟合更贴人）；" +
            "切回旧内核后，评分历史不丢，但记忆强度读数是换算近似。",
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(AppTheme.space.sm),
            modifier = Modifier.selectableGroup(),
        ) {
            KernelChoices.forEach { (id, label) ->
                Column(modifier = Modifier.weight(1f)) {
                    ChoiceTile(
                        label = label,
                        selected = settings.schedulingKernel == id,
                        onClick = { onKernel(id) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    // 文档 §③：FSRS 选项挂「推荐」角标（旧内核那一格留空位，两磁贴仍等高）。
                    if (id == "FSRS") {
                        Text(
                            text = "推荐",
                            style = AppTheme.texts.caption.copy(color = colors.accentInk),
                            modifier = Modifier.padding(top = AppTheme.space.xs),
                        )
                    } else {
                        Spacer(modifier = Modifier.height(AppTheme.space.xs))
                    }
                }
            }
        }
        // 文档 §③：旧内核灰字「仅维护、不再演进」——选不选都常驻说清旧内核现在的定位。
        Text(
            text = "半衰期旧内核：仅维护、不再演进。评分历史保留，记忆强度读数为换算近似。",
            style = AppTheme.texts.caption.copy(color = colors.secondaryText),
            modifier = Modifier.padding(top = AppTheme.space.xs),
        )
    }
    HorizontalDivider(color = colors.divider)
    SettingBlock(
        title = "先自评把握再评分",
        hint = "翻面或提交前，先让你点一下「有多大把握」，再打分。把自评和实际记得程度对上，" +
            "高把握却答错会被提前送回复习。关掉就退回评完不留自评的老样子。",
        trailing = {
            Switch(
                checked = settings.confidenceEnabled,
                onCheckedChange = onConfidence,
                modifier = Modifier.testTag(SwitchConfidenceTag),
                colors = SwitchDefaults.colors(
                    checkedTrackColor = colors.accentInk,
                    checkedBorderColor = colors.accentInk,
                    checkedThumbColor = colors.card,
                    uncheckedTrackColor = colors.divider,
                    uncheckedBorderColor = colors.divider,
                    uncheckedThumbColor = colors.card,
                ),
            )
        },
    )
    HorizontalDivider(color = colors.divider)
    SettingBlock(
        title = "交错练习",
        hint = "多学科的一轮刷题把同科的题打散着出，而不是同科连着来。混着练当下更容易卡壳，" +
            "但卡壳本身就是在费力提取，往往记起来更稳；只有一个学科时本就不打散。关掉即按取数原序出。",
        trailing = {
            Switch(
                checked = settings.interleavingEnabled,
                onCheckedChange = onInterleaving,
                modifier = Modifier.testTag(SwitchInterleavingTag),
                colors = SwitchDefaults.colors(
                    checkedTrackColor = colors.accentInk,
                    checkedBorderColor = colors.accentInk,
                    checkedThumbColor = colors.card,
                    uncheckedTrackColor = colors.divider,
                    uncheckedBorderColor = colors.divider,
                    uncheckedThumbColor = colors.card,
                ),
            )
        },
    )
    // v3.0-C Task 6：题面层那一格，紧跟学科交错（两层在 planQuestionQueue 里就是叠着的这个顺序）。
    // 文案从 T5 那个纯函数取，界面里不留第二份 —— 整句由 QuestionQueuePlannerTest 逐字钉着。
    HorizontalDivider(color = colors.divider)
    SettingBlock(
        title = "相似题打散",
        hint = semanticInterleaveHint(),
        trailing = {
            Switch(
                checked = settings.semanticInterleaveEnabled,
                onCheckedChange = onSemanticInterleave,
                modifier = Modifier.testTag(SwitchSemanticTag),
                colors = SwitchDefaults.colors(
                    checkedTrackColor = colors.accentInk,
                    checkedBorderColor = colors.accentInk,
                    checkedThumbColor = colors.card,
                    uncheckedTrackColor = colors.divider,
                    uncheckedBorderColor = colors.divider,
                    uncheckedThumbColor = colors.card,
                ),
            )
        },
    )
}

/**
 * 一格设置：标题 + 控件（可选）+ 下面一行小字，说清这条**影响什么**。
 *
 * [hint] 恒为 `texts.caption` + `colors.secondaryText`（本仓的次要文字档），
 * [error] 走同族 `warningInk` —— 校验失败时它顶替的是提示那一行，不额外把布局撑高。
 * [trailing] 挂在标题行右端（开关、次要文字按钮）。
 */
@Composable
private fun SettingBlock(
    title: String,
    hint: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    content: (@Composable () -> Unit)? = null,
) {
    val colors = AppTheme.colors
    val texts = AppTheme.texts
    Column(modifier = modifier.fillMaxWidth().padding(vertical = AppTheme.space.md)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = title, style = texts.cardTitle, modifier = Modifier.weight(1f))
            trailing?.invoke()
        }
        if (content != null) {
            Spacer(modifier = Modifier.height(AppTheme.space.sm))
            content()
        }
        Spacer(modifier = Modifier.height(AppTheme.space.sm))
        Text(text = hint, style = texts.caption.copy(color = colors.secondaryText))
        if (error != null) {
            Spacer(modifier = Modifier.height(AppTheme.space.xs))
            Text(text = error, style = texts.caption.copy(color = colors.warningInk))
        }
    }
}

/**
 * 磁贴式单选项（同一份写法见 `HabitCreateScreen` 的目标天数那一排）：
 * 选中 = 实底强调色容器（`accentInk` 底 + `onAccent` 字），未选中 = 卡面 + 分割线描边。
 */
@Composable
private fun ChoiceTile(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    val texts = AppTheme.texts
    Box(
        modifier = modifier
            // 格体只有 ~36dp 高，够不上 48dp 最小可点目标（终审 I9）：挂在链首，
            // 只撑不可见的点击槽位，clip/background/border 都在它下游
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(AppTheme.radius.md))
            .background(if (selected) colors.accentInk else colors.card)
            .border(
                width = 1.dp,
                color = if (selected) colors.accentInk else colors.divider,
                shape = RoundedCornerShape(AppTheme.radius.md),
            )
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(vertical = AppTheme.space.sm),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = texts.aux.copy(
                color = if (selected) colors.onAccent else colors.primaryText,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            maxLines = 1,
        )
    }
}

/**
 * 清单里的一场考试：五个字段各是旧「考试日」格那一套写法（`rememberSaveable` 文本 + `edited`
 * 脏标 + 双向同步守卫 + [DebounceMs] 静默后写），外加一行 ramp 说明。
 * `internal` 是为了渲染守卫能在 JVM 里直接摆这一行（同 [SchedulePracticeSettings] 的先例：
 * 整页要 [SettingsViewModel]，背后是 Room，起不来）。
 *
 * 状态键用 `entry.epochDay`：写回后日期变了，整行按库里的新值重新落一遍（文本被规范化，
 * `edited` 归 false）；日期没变则保住用户正在敲的手。两行同日考试也各占各的组合位置，不串写。
 */
@Composable
internal fun ExamRowBlock(
    index: Int,
    entry: ExamEntry,
    onPatch: (ExamEntry) -> Unit,
    onRemove: () -> Unit,
) {
    val colors = AppTheme.colors
    val texts = AppTheme.texts
    var name by rememberSaveable(entry.epochDay) { mutableStateOf(entry.name) }
    var dateText by rememberSaveable(entry.epochDay) { mutableStateOf(LocalDate.ofEpochDay(entry.epochDay).toString()) }
    var subjectsText by rememberSaveable(entry.epochDay) { mutableStateOf(examSubjectsToText(entry.subjects)) }
    var sprintText by rememberSaveable(entry.epochDay) { mutableStateOf((entry.rSprint * 100).roundToInt().toString()) }
    var windowText by rememberSaveable(entry.epochDay) { mutableStateOf(entry.windowDays.toString()) }
    var edited by rememberSaveable(entry.epochDay) { mutableStateOf(false) }
    val errors = validateExamDraft(dateText, sprintText, windowText)
    LaunchedEffect(name, dateText, subjectsText, sprintText, windowText, edited) {
        if (!edited) return@LaunchedEffect
        delay(DebounceMs)
        val next = examFromDraft(
            name = name,
            dateText = dateText,
            subjects = examSubjectsFromText(subjectsText),
            sprintText = sprintText,
            windowText = windowText,
            fallback = entry,
        )
        if (next != null && next != entry) onPatch(next)
    }
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(AppTheme.space.sm)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = "第 ${index + 1} 场", style = texts.cardTitle, color = colors.primaryText, modifier = Modifier.weight(1f))
                TextButton(
                    onClick = {
                        edited = true
                        onRemove()
                    },
                    // 文字按钮本体约 20dp 高，够不上 48dp（终审 I9 那条口径）
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) { Text(text = "删除", color = colors.warningInk) }
            }
            AppTextField(
                value = name,
                onValueChange = { name = it; edited = true },
                placeholder = "期末考",
                modifier = Modifier.fillMaxWidth(),
            )
            AppTextField(
                value = dateText,
                onValueChange = { dateText = it; edited = true },
                placeholder = "2026-12-19",
                isError = errors.date != null,
                modifier = Modifier.fillMaxWidth(),
            )
            FieldError(errors.date, colors.warningInk, texts.caption)
            AppTextField(
                value = subjectsText,
                onValueChange = { subjectsText = it; edited = true },
                placeholder = "数学、物理（留空=全部学科）",
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(AppTheme.space.sm)) {
                // 两格并排只靠 placeholder 认不得谁是谁（填了字就没了），label 行是读屏唯一的信息源
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "冲刺保留 %", style = texts.caption, color = colors.secondaryText)
                    AppTextField(
                        value = sprintText,
                        onValueChange = { sprintText = it; edited = true },
                        placeholder = "95",
                        keyboardType = KeyboardType.Number,
                        isError = errors.sprint != null,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "提前天数", style = texts.caption, color = colors.secondaryText)
                    AppTextField(
                        value = windowText,
                        onValueChange = { windowText = it; edited = true },
                        placeholder = "30",
                        keyboardType = KeyboardType.Number,
                        isError = errors.window != null,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            FieldError(errors.sprint, colors.warningInk, texts.caption)
            FieldError(errors.window, colors.warningInk, texts.caption)
            Text(text = rampHint(entry.windowDays), style = texts.caption, color = colors.secondaryText)
        }
    }
}

/** 一格的错误串：没有就不占位（`SettingBlock` 那个 error 参数管的是整块，逐格错误要自己落） */
@Composable
private fun FieldError(message: String?, color: Color, style: TextStyle) {
    if (message == null) return
    Text(text = message, style = style, color = color)
}

/** 占用统计正文：三格一排，两排计数 + 一行体积；`stats == null` 时是「还在算」而不是 0。 */
@Composable
private fun StatsBody(stats: StorageStats?, context: Context) {
    val colors = AppTheme.colors
    val texts = AppTheme.texts
    if (stats == null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                color = colors.accent,
                strokeWidth = 2.dp,
            )
            Spacer(modifier = Modifier.width(AppTheme.space.sm))
            Text(text = "正在统计本机数据…", style = texts.caption)
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(AppTheme.space.md)) {
        Row(horizontalArrangement = Arrangement.spacedBy(AppTheme.space.md)) {
            StatCell(value = "${stats.words}", label = "单词", modifier = Modifier.weight(1f))
            StatCell(value = "${stats.questions}", label = "题目", modifier = Modifier.weight(1f))
            StatCell(value = "${stats.mistakes}", label = "错题", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(AppTheme.space.md)) {
            StatCell(value = "${stats.habits}", label = "打卡记录", modifier = Modifier.weight(1f))
            StatCell(value = "${stats.books}", label = "书目", modifier = Modifier.weight(1f))
            StatCell(
                value = Formatter.formatShortFileSize(context, stats.imageBytes),
                label = "错题图片",
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            text = "数据库文件 ${Formatter.formatShortFileSize(context, stats.dbBytes)}",
            style = texts.caption.copy(color = colors.secondaryText),
        )
    }
}

/** 统计格：数字用 `cardTitle`（不是 `statValue` 的 34sp —— 这里三格并排，34sp 会把行高撑乱）。 */
@Composable
private fun StatCell(value: String, label: String, modifier: Modifier = Modifier) {
    val texts = AppTheme.texts
    Column(modifier = modifier) {
        Text(text = value, style = texts.cardTitle, maxLines = 1)
        Spacer(modifier = Modifier.height(AppTheme.space.xs))
        Text(text = label, style = texts.caption)
    }
}
