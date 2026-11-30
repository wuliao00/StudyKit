package com.studykit.ui.study

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studykit.data.memory.ExamPolicy
import com.studykit.tips.StudyTips
import com.studykit.tips.TipEvent
import com.studykit.ui.bulkimport.BulkEntries
import com.studykit.ui.bulkimport.BulkScreen
import com.studykit.ui.bulkimport.ImportViewModel
import com.studykit.ui.bulkimport.QuestionPhotoRationale
import com.studykit.ui.bulkimport.dispatchEntryAction
import com.studykit.ui.bulkimport.rememberQuestionPhotoImport
import com.studykit.ui.components.AppButton
import com.studykit.ui.components.AppCard
import com.studykit.ui.components.AppPill
import com.studykit.ui.components.BouncyIconButton
import com.studykit.ui.components.ConfettiBurst
import com.studykit.ui.components.EntryMenuButton
import com.studykit.ui.components.HeroSummaryCard
import com.studykit.ui.components.RingGauge
import com.studykit.ui.components.TipCard
import com.studykit.ui.motion.MotionSpec
import com.studykit.ui.motion.StaggeredIn
import com.studykit.ui.motion.rememberPressScale
import com.studykit.ui.theme.AppTheme
import java.time.LocalDate
import kotlinx.coroutines.delay

/**
 * 学习首页（学习 Tab）：页标题 + 今日任务 hero 卡（进度环 + 火焰徽章）、统计磁贴、三张入口卡片。
 * 颜色与文字样式统一取 `AppTheme`；间距/圆角取 `AppTheme.space` / `AppTheme.radius` 的 dp 常量。
 *
 * v2.7.0.1：右上角那颗「＋录入」从「只能录一个单词」扩成一张小菜单（决策表在 [BulkEntries]），
 * 其中「拍照录入题目」就地拉起相机、OCR 后直接进既有的预览屏 —— 其余项都只是往 [onNavigate] 递一条既有路由。
 */
@Composable
fun StudyHomeScreen(
    viewModel: StudyViewModel,
    importViewModel: ImportViewModel,
    onOpenWords: () -> Unit,
    onStartQuiz: () -> Unit,
    onOpenMockExam: () -> Unit,
    onOpenMistakes: () -> Unit,
    onAddQuestion: () -> Unit,
    onBulkImportQuestions: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenOcrReview: () -> Unit,
    /** task-7 A：空词库时「去装四级词书」走现有词书商店（唯一联网界面），不新造网络入口 */
    onOpenDictStore: () -> Unit,
    onNavigate: (String) -> Unit,
    onPreviewImport: () -> Unit,
    onPhotoNeedsFormatting: () -> Unit,
) {
    val colors = AppTheme.colors
    val texts = AppTheme.texts
    val state by viewModel.homeState.collectAsStateWithLifecycle()
    val pendingReview by viewModel.pendingReviewCount.collectAsStateWithLifecycle()
    val signInSummary by viewModel.signInSummary.collectAsStateWithLifecycle()
    val signInEvent by viewModel.signInEvent.collectAsStateWithLifecycle()
    val signInMilestone by viewModel.signInMilestone.collectAsStateWithLifecycle()
    var showSignInCalendar by rememberSaveable { mutableStateOf(false) }
    // 「今天从哪开始」：真实题库是否为空（决定小测那步是「开始小测」还是「去录题」）
    val quizSubjects by viewModel.quizSubjects.collectAsStateWithLifecycle()
    var showWhySheet by rememberSaveable { mutableStateOf(false) }
    // 渐近披露：「更多学习方式」默认折叠，只在本次页面停留内记住展开态
    var moreWaysExpanded by rememberSaveable { mutableStateOf(false) }
    // 每日重置：收起只收起当天，日期对不上就重新出现（写入点见 StudyViewModel.dismissDailyStartCard）
    val guideDismissedToday = AppTheme.settings.dailyStartDismissedEpochDay == LocalDate.now().toEpochDay()
    LaunchedEffect(signInMilestone) {
        if (signInMilestone != null) {
            delay(2_600)
            viewModel.clearSignInMilestone()
        }
    }
    // 拍照录题就地完成（相机 → OCR → 预览屏），不另开一屏；菜单里其余项走路由。
    // 解析不出分列时，文字放进题库编辑页（不自动切错题本）。
    val photoImport = rememberQuestionPhotoImport(
        importViewModel,
        onPreviewImport,
        onPhotoNeedsFormatting,
        onOpenSettings,
    )

    // ── SIXTY_SIX 贴士（计划 B Task 17 Step 2b / spec §8）：火焰徽章天数恰好走到 21 那天，
    // 在 hero 下方挂一次「21 天不是终点、66 天才是中位数」——每次安装一次（sixtySixTipSeen）。
    // 判定全部在 [SixtySixTip]（纯函数，SixtySixTipTest 钉住 20/21/22 三条口径）：
    //  - 点亮只看 [SixtySixTip.shouldLatch]，点亮那一帧就把 sixtySixTipSeen 落库（只弹一次）；
    //  - 画不画看 [SixtySixTip.shouldShow]：天数走过 21（明天再学一次就是 22）这一枚状态自动复位，
    //    不把已经过去的 21 天一直留在 hero 下面。
    val sixtySixTipSeen = AppTheme.settings.sixtySixTipSeen
    var sixtySixLatched by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.streakDays, sixtySixTipSeen) {
        if (SixtySixTip.shouldLatch(streakDays = state.streakDays, tipSeen = sixtySixTipSeen)) {
            sixtySixLatched = true
            viewModel.markSixtySixTipSeen()
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = AppTheme.space.pageH),
        ) {
        Spacer(Modifier.height(AppTheme.space.sm))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = "学习", style = texts.largeTitle)
            Spacer(Modifier.weight(1f))
            if (photoImport.isBusy()) {
                Text(text = "识别中…", style = texts.caption, color = colors.secondaryText)
            }
            EntryMenuButton(
                items = BulkEntries.menuFor(BulkScreen.STUDY_HOME),
                onSelect = { action ->
                    dispatchEntryAction(
                        action,
                        navigate = onNavigate,
                        openCamera = photoImport.start,
                    )
                },
            )
            // 设置入口。这枚图标旁边**没有**等价文字（与底栏"图标 + label 同一语义节点"那种相反），
            // 所以必须给 contentDescription，否则读屏只会念出一个 unnamed 按钮。
            // 触摸目标由 IconButton 自身保证 48dp，不再叠 minimumInteractiveComponentSize。
            BouncyIconButton(
                icon = Icons.Outlined.Settings,
                contentDescription = "设置",
                onClick = onOpenSettings,
                tint = colors.secondaryText,
            )
        }

        if (photoImport.isRationaleVisible()) QuestionPhotoRationale()

        // 里程碑提示走正常流内横幅，不悬浮盖住 Hero；2.6 秒后自动收起，内容只是轻推一下。
        AnimatedVisibility(
            visible = signInMilestone != null,
            enter = fadeIn() + scaleIn(initialScale = 0.94f),
            exit = fadeOut(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = AppTheme.space.sm),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = CircleShape,
                    color = colors.goldSoft,
                    contentColor = colors.goldInk,
                    shadowElevation = AppTheme.elevation.hairline,
                ) {
                    Text(
                        text = "连续签到 " + (signInMilestone ?: 0) + " 天，保持住！",
                        style = texts.caption.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                        modifier = Modifier.padding(horizontal = AppTheme.space.md, vertical = AppTheme.space.sm),
                    )
                }
            }
        }

        // 主动用户改版（docs/active-user-redesign.md）：首屏第一个东西不是教程，而是
        // 「今天从哪开始」——三件 30~90 秒的小事，每行点一下就开始，做完立刻打勾。
        // 放在 hero 之上是刻意的：先回答「我现在做什么」，再回答「我今天做了多少」。
        if (!guideDismissedToday) {
            Spacer(Modifier.height(AppTheme.space.md))
            StaggeredIn(index = 0) {
                DailyStartCard(
                    plan = DailyStartPlanner.plan(
                        signedToday = signInSummary.signedToday,
                        currentStreak = signInSummary.currentStreak,
                        reviewedToday = state.reviewedToday,
                        dueCount = state.dueCount,
                        wordTotal = state.totalCount,
                        practicedToday = state.practicedToday,
                        hasQuestions = quizSubjects.isNotEmpty(),
                    ),
                    onStepAction = { key ->
                        when (key) {
                            // 签到：没签就直接签（复用既有动作 → 既有的彩带/里程碑都会照常触发）；
                            // 已签就打开签到日历 —— 完成之后仍有一条真实的路，不是死路。
                            DailyStartPlanner.KEY_SIGN_IN ->
                                if (signInSummary.signedToday) {
                                    showSignInCalendar = true
                                } else {
                                    viewModel.signInToday()
                                }
                            DailyStartPlanner.KEY_REVIEW -> onOpenWords()
                            // 题库为空时「去录题」走单条录入；有题才进练习页，不给死入口。
                            DailyStartPlanner.KEY_QUIZ -> {
                                if (quizSubjects.isEmpty()) onAddQuestion() else onStartQuiz()
                            }
                        }
                    },
                    onWhy = { showWhySheet = true },
                    onDismiss = { viewModel.dismissDailyStartCard() },
                )
            }
        }

        // task-7 A：空词库时的「60 秒开始」——先给一条 30 秒能做完的真实任务：
        // 看首次建库预置的 3 道示例错题（review_at 已到期），或去词书商店装一本四级词书。
        // 只在词库为空时出现；装了词就自动消失，不占老用户的首屏。
        if (state.totalCount == 0) {
            Spacer(Modifier.height(AppTheme.space.md))
            StaggeredIn(index = 1) {
                QuickStartCard(
                    onOpenSampleMistakes = onOpenMistakes,
                    onOpenDictStore = onOpenDictStore,
                )
            }
        }

        Spacer(Modifier.height(AppTheme.space.md))
        // v3.2：hero 也加入同一支入场序列（原来是"整块瞬间出现"），
        // 下面三张入口卡顺延 1/2/3 级；每级 40ms，展开时像光先把主卡点亮。
        StaggeredIn(index = 0) {
            TodayHeroCard(
                todayDone = state.todayDone,
                dueCount = state.dueCount,
                streakDays = state.streakDays,
                onStart = onOpenWords,
            )
        }

        // 连续满 21 天那次的一次性提醒（hero 正下方，紧贴火焰徽章的语义落点）。
        // 走现成的 TipCard，不新增颜色；文案与证据都由 StudyTips 单点维护。
        if (SixtySixTip.shouldShow(streakDays = state.streakDays, latched = sixtySixLatched)) {
            StudyTips.forEvent(TipEvent.StreakReached(state.streakDays))?.let { tip ->
                Spacer(Modifier.height(AppTheme.space.sm))
                TipCard(tip = tip, modifier = Modifier.fillMaxWidth())
            }
        }

        Spacer(Modifier.height(AppTheme.space.md))
        // v3.2：三块各自独立的灰卡收成一条数据带 —— 同一张卡面、两枚细分割线。
        // 三个数从"三块板子"变成"同一组读数"，重点仍由上面的 hero 承担；
        // 标签在上、数值在下，长值（1165）不再把标签挤成两行。
        MetricsStrip(
            items = listOf(
                "${state.dueCount}" to "今日待复习",
                "${state.totalCount}" to "单词总数",
                "${state.masteredCount}" to "已掌握",
            ),
        )

        // 「明天预计复习 N 词 · 到时候大约还记得 X%」这一行同时兼任记忆看板的入口：
        // 它讲的就是"接下来要还多少债、到时候还剩多少"，点进去看详情是同一个心智动作，
        // 不必再摆一枚孤立的"统计"按钮。
        // N=0 时仍是「明天没有排期」——没排期却说"记得 0%"是废话（v2.5 §2.3）。
        Spacer(Modifier.height(AppTheme.space.sm))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(AppTheme.radius.md))
                .clickable(onClick = onOpenStats)
                .padding(horizontal = AppTheme.space.sm, vertical = AppTheme.space.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 文案变长是刻意的：这一句要在窄屏上折成两行，而不是被省略号吃掉。
            // 所以这里保持 `weight(1f)`（填满剩余宽度）+ 不设 maxLines/overflow ——
            // 本仓有一次为救折行写 `weight(1f, fill = false)`，真机上把名字压成了省略号。
            Text(
                text = tomorrowLine(state.tomorrow),
                style = texts.caption,
                color = colors.secondaryText,
                modifier = Modifier.weight(1f),
            )
            Text(text = "记忆看板 ›", style = texts.caption, color = colors.accentInk)
        }

        Spacer(Modifier.height(AppTheme.space.lg))

        // v3.17：每日签到卡。放在 hero/统计读数之后、入口卡之前 —— 先看见今天学了什么，
        // 再决定"今天来不来"；签到本身是低门槛动作，不抢占主行动的位置。
        StaggeredIn(index = 1) {
            DailySignInCard(
                summary = signInSummary,
                onSignIn = { viewModel.signInToday() },
                onOpenCalendar = { showSignInCalendar = true },
            )
        }
        Spacer(Modifier.height(AppTheme.space.md))

        // 「背单词」那张入口卡已删：它的职责被上面 hero 里的实心主行动接手了。
        // 留着的代价是同一屏出现两条通往同一个地方的路，而且那条路和「题库练习」「错题本」
        // 长得一模一样 —— 这屏就不再有一个"该往哪走"的答案。
        StaggeredIn(index = 2) {
            EntryCard(
                icon = Icons.Outlined.CheckCircle,
                iconColor = colors.success,
                iconContainerColor = colors.successSoft,
                title = "题库练习",
                caption = "按学科刷题 · 答错自动入错题本",
                onClick = onStartQuiz,
                trailing = {
                    BouncyIconButton(
                        icon = Icons.Filled.Add,
                        contentDescription = "录入题目",
                        onClick = onAddQuestion,
                        tint = colors.accentInk,
                    )
                    // 批量入口与单条录入并排：图标刻意用本题卡自己的 CheckCircle（core 图标集里
                    // 没有「多行/导入」形状，硬凑一个反而看不出区别），区别由 contentDescription 承担。
                    BouncyIconButton(
                        icon = Icons.Outlined.CheckCircle,
                        contentDescription = "批量录入题目",
                        onClick = onBulkImportQuestions,
                        tint = colors.accentInk,
                    )
                },
            )
        }
        Spacer(Modifier.height(AppTheme.space.md))

        // 渐进披露（论文第 4 条）：首屏只留「题库练习」这一条主入口，模考 / 错题本 / 待校对
        // 收进「更多学习方式」折叠区。功能一个都没删，只是不跟主入口抢第一屏。
        MoreWaysSection(
            expanded = moreWaysExpanded,
            onToggle = { moreWaysExpanded = !moreWaysExpanded },
            pendingReview = pendingReview,
            mistakeCount = state.mistakeCount,
            onOpenMockExam = onOpenMockExam,
            onOpenMistakes = onOpenMistakes,
            onOpenOcrReview = onOpenOcrReview,
        )
            Spacer(Modifier.height(AppTheme.space.lg))
        }
        if (signInEvent > 0L) {
            ConfettiBurst(trigger = signInEvent, modifier = Modifier.matchParentSize())
        }
    }

    if (showSignInCalendar) {
        SignInCalendarSheet(
            summary = signInSummary,
            onDismiss = { showSignInCalendar = false },
            onMakeUp = { date -> viewModel.makeUpSignIn(date) },
            onUndoMakeUp = { date -> viewModel.undoMakeUpSignIn(date) },
            onSignIn = {
                viewModel.signInToday()
                // 从日历里签到时收起弹层，让首页的彩带能被看见；卡片上的签到则保持当前页。
                showSignInCalendar = false
            },
        )
    }

    // 「为什么这样安排」：一张很轻的底部弹层（本地优先 / 可撤销 / 无账号），不是教程。
    if (showWhySheet) {
        WhyThisWorksSheet(onDismiss = { showWhySheet = false })
    }
}

/**
 * 今日任务 hero 卡：左侧 88dp 进度环（完成次数 / 今日总任务，达成转 `goldInk`——
 * 纯 `gold` 在浅色卡面只有 1.79:1，细环几乎看不见），
 * 右侧「今日待办」标题 + `todayDone / total` 大数 + 连续学习火焰徽章。
 *
 * `todayDone` 统计的是**复习/练习次数**（会话数），不是学习天数，因此文案只报「今日待办」计数、
 * 不出现「天」字；「连续 X 天」只属于 [FlameBadge]（`streakDays`，由单词复习与题目练习共同驱动）。
 * 标题用「待办」而非「任务」：`dueCount` 含逾期项，「任务」会高估今日口径。
 *
 * 参数只收 hero 渲染所需的三个字段（而非整个 [StudyHomeUiState]）：
 * `mistakeCount/totalCount` 等其余字段变化时不触发本卡重组。
 * 容器保持 88dp 正方形：`RingGauge` 已在容器内双向居中（弧不再锚定左上角），但直径仍取
 * `minDimension`，正方形才能让环的大小与容器高度解耦。
 */
@Composable
private fun TodayHeroCard(
    todayDone: Int,
    dueCount: Int,
    streakDays: Int,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    val texts = AppTheme.texts
    // 每日词数目标来自设置（AppSettings.dailyWordGoal，默认 20）。这里只做陈述：
    // 达成不改配色 —— 环的 gold 达成态由"待办清零"这件事实驱动（见下面 progress 的注释），
    // 目标只是给用户一个"今天到哪算够"的参照，不该反过来劫持那套语义。
    val goal = AppTheme.settings.dailyWordGoal
    val total = todayDone + dueCount
    // 空日（total == 0）显示空环而非满环：gold/达成态须由真实完成数驱动，
    // progress >= 1f 在 0/0 下不再可能
    val progress = if (total == 0) 0f else todayDone.toFloat() / total

    HeroSummaryCard(
        label = "今日待办",
        value = "$todayDone / $total",
        // 目标梯度提示（GoalCue 纯函数，GoalCueTest 钉着）：未完成时陈述"还差几词"，
        // 达成退回原来那句"已完成"（GoalCue 对达成/非法目标返回 null = 梯度那句不出现）。
        // 走现成的 caption 槽，不新增颜色、不再加第二行重复的"还差"。
        caption = GoalCue.text(done = todayDone, goal = goal) ?: "今日目标 $goal 词，已完成",
        actionLabel = "去背单词",
        onAction = onStart,
        modifier = modifier,
        leading = {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                RingGauge(
                    progress = progress,
                    modifier = Modifier.fillMaxSize(),
                    strokeWidth = 9.dp,
                    color = if (progress >= 1f && total > 0) colors.goldInk else colors.accent,
                    // v3.2：环底从 divider 改成 14% 的主文字色 —— 旧版在夜间那圈几乎看不见，
                    // 看上去像一条断掉的弧。
                    trackColor = colors.primaryText.copy(alpha = 0.14f),
                )
                // 环心读数用既有的 statValue 原样：这里此前是 `statValue.copy(fontSize = 28.sp)`，
                // 凭空造了一个刻度外的字号。statValue 本就是「粗体 + (-0.5)sp 字距」的大数字档，
                // 与 28sp 那份是同一血脉（pageTitle 是 22sp SemiBold，换了等于换一档字重），
                // 且刷题结果页 132dp 环的环心数字用的就是它 —— 两页的环心数同一档。
                Text(text = "$todayDone", style = texts.statValue)
            }
        },
        supporting = {
            Column {
                // 考试倒计时来自设置（未设置时整行不存在，不显示"还剩 0 天"那种废话）。
                // v3.0-B：哪一场由清单决定（`AppSettings.examForCountdown`），整句话由 [countdownLine] 给。
                // 评审 1 之后页面**不做任何调度查表**：只交严格度与清单，base 与那一次 ramp
                // 都在 countdownLine 里取 `MemoryScheduler.baseTargetRecall`（排期侧同一个实现）。
                // 旧形状传的是 `schedulingForSubject(...).targetRecall` —— 已 ramp 的输出再 ramp，
                // 屏幕印的是"ramp 的 ramp"（RELAXED + 全学科考试 10 天：调度 90%，屏幕 93%）。
                // `line == null` 与 `exam == null` 恒同步（契约在 countdownLine），第二个判空只为
                // 取色时的 daysLeft 智能转换（评审 5：删掉了 `?.let` 套 `if (line != null)` 的双层死枝）。
                // 位置 / 字号 / 配色 / 与火焰徽章之间那条 Spacer 全部保持原样，只换参数。
                val settings = AppTheme.settings
                val today = LocalDate.now()
                val exam = settings.examForCountdown(today)
                val line = countdownLine(exam, today, settings.reviewStrictness, settings.examList)
                if (line != null && exam != null) {
                    Text(
                        text = line,
                        style = texts.caption,
                        color = if (ExamPolicy.daysLeft(exam, today) in 0..7) colors.warningInk else colors.secondaryText,
                    )
                    if (streakDays > 0) Spacer(Modifier.height(AppTheme.space.sm))
                }
                if (streakDays > 0) FlameBadge(days = streakDays)
            }
        },
    )
}

/**
 * 连续学习火焰徽章：进场时 0.4 → 1 的 snap spring 弹入，容器是一枚
 * [AppPill]（goldSoft 底 + goldInk 文案，T15 墨水批次：gold 作字仅 1.79:1，goldInk 压这层柔底 5.42:1）。
 *
 * 进场缩放挂在 [AppPill] 的 `modifier` 上 ⇒ 落在整枚药丸（含柔底）之外一层，与迁移前
 * `graphicsLayer → clip → background` 的层次一致。波 3 把全 app 的状态药丸收进同一份实现，
 * 圆角因此与书架/单词库/错题本同批从 `radius.md` 变 `radius.sm`。
 */
@Composable
private fun FlameBadge(days: Int) {
    val colors = AppTheme.colors
    // saveable：转屏后 born 直接恢复为 true ⇒ 目标值不再从 0.4f 起步，徽章不会凭空再弹一次
    var born by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { born = true }
    val s by animateFloatAsState(
        targetValue = if (born) 1f else 0.4f,
        animationSpec = MotionSpec.snap,
        label = "flame",
    )
    AppPill(
        container = colors.goldSoft,
        ink = colors.goldInk,
        // 🔥 是这枚徽章的**装饰**符号（旁边「连续 N 天」就是它的等价文字），留着会让 TalkBack
        // 念成「火焰 连续 5 天」（终审 I9）。图形照旧绘制，只把朗读换成去掉表情的那句：
        // clearAndSetSemantics 会清掉 AppPill 内部 Text 的语义，再由这里给一条等价的。
        label = "🔥 连续 $days 天",
        modifier = Modifier
            .graphicsLayer {
                scaleX = s
                scaleY = s
            }
            .clearAndSetSemantics {
                contentDescription = "连续学习 $days 天"
            },
    )
}

/**
 * task-7 A：空词库时的「60 秒开始」卡。
 *
 * 首次建库已经预置 3 道示例错题（[com.studykit.data.FirstRunSeeder]），且 review_at 已到期：
 * 一个新用户不用先「设置」什么，点「先看示例错题」就能在 60 秒内完成一次真实重做。
 * 另一条路是去词书商店装一本四级词书 —— 走现有 [com.studykit.ui.study.DictStoreScreen]，
 * 不新造网络入口。词库一有词，这张卡就让位给正常的首页。
 */
@Composable
private fun QuickStartCard(
    onOpenSampleMistakes: () -> Unit,
    onOpenDictStore: () -> Unit,
) {
    val colors = AppTheme.colors
    val texts = AppTheme.texts
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(colors.accentSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = colors.accentInk,
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(Modifier.width(AppTheme.space.md))
            Column(Modifier.weight(1f)) {
                Text(text = "60 秒开始", style = texts.cardTitle)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "不用先设置。先看 3 道示例错题，或装一本四级词书。",
                    style = texts.caption,
                    color = colors.secondaryText,
                )
            }
        }
        Spacer(Modifier.height(AppTheme.space.md))
        Row(horizontalArrangement = Arrangement.spacedBy(AppTheme.space.sm)) {
            AppButton(
                text = "先看示例错题",
                onClick = onOpenSampleMistakes,
                modifier = Modifier.weight(1f),
            )
            AppButton(
                text = "去装四级词书",
                onClick = onOpenDictStore,
                secondary = true,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * 「更多学习方式」折叠区：模考 / 错题本 / 待校对从首屏收进这一条。
 *
 * 折叠而不是删除：这三件事都还在，只是第一屏只保留一个答案（题库练习）；
 * 需要它们的人点一下就能展开，标题行顺带报出「模考 · 错题本 · 待校对 N 道」，
 * 折叠态也不藏信息。展开/收起用既有 AnimatedVisibility（与里程碑横幅同一套动效）。
 */
@Composable
private fun MoreWaysSection(
    expanded: Boolean,
    onToggle: () -> Unit,
    pendingReview: Int,
    mistakeCount: Int,
    onOpenMockExam: () -> Unit,
    onOpenMistakes: () -> Unit,
    onOpenOcrReview: () -> Unit,
) {
    val colors = AppTheme.colors
    val texts = AppTheme.texts
    val summary = buildString {
        append("模考 · 错题本")
        if (pendingReview > 0) append(" · 待校对 ").append(pendingReview).append(" 道")
    }
    val stateText = if (expanded) "已展开，点按收起" else "点按展开"
    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = "更多学习方式，" + stateText }
            .clickable(role = Role.Button, onClick = onToggle),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(colors.divider.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.List,
                    contentDescription = null,
                    tint = colors.secondaryText,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(AppTheme.space.md))
            Column(Modifier.weight(1f)) {
                Text(text = "更多学习方式", style = texts.cardTitle)
                Spacer(Modifier.height(2.dp))
                Text(text = summary, style = texts.caption)
            }
            Icon(
                imageVector = if (expanded) {
                    Icons.Outlined.KeyboardArrowUp
                } else {
                    Icons.Outlined.KeyboardArrowDown
                },
                contentDescription = null,
                tint = colors.secondaryText,
                modifier = Modifier.size(22.dp),
            )
        }
    }
    AnimatedVisibility(
        visible = expanded,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
    ) {
        Column {
            Spacer(Modifier.height(AppTheme.space.sm))
            EntryCard(
                icon = Icons.Outlined.CheckCircle,
                iconColor = colors.accent,
                iconContainerColor = colors.accentSoft,
                title = "模考",
                caption = "一次作答整卷 · 交卷后才逐题看反馈",
                onClick = onOpenMockExam,
            )
            Spacer(Modifier.height(AppTheme.space.sm))
            EntryCard(
                icon = Icons.Outlined.Close,
                iconColor = colors.warning,
                iconContainerColor = colors.warningSoft,
                title = "错题本",
                caption = mistakeCount.toString() + " 道待掌握",
                onClick = onOpenMistakes,
            )
            // 待校对是「有东西要处理」才出现的入口：0 道时整行不存在，与原来同一条纪律。
            if (pendingReview > 0) {
                Spacer(Modifier.height(AppTheme.space.sm))
                EntryCard(
                    icon = Icons.Outlined.CheckCircle,
                    iconColor = colors.warning,
                    iconContainerColor = colors.warningSoft,
                    title = "待校对题目",
                    caption = pendingReview.toString() + " 道 · 先核对再进复习",
                    onClick = onOpenOcrReview,
                )
            }
        }
    }
}

/** 入口卡片：圆形图标（soft 底色）+ 标题 + 说明，可选尾部操作按钮；点击默认 ripple */
@Composable
private fun EntryCard(
    icon: ImageVector,
    iconColor: Color,
    iconContainerColor: Color,
    title: String,
    caption: String,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    val texts = AppTheme.texts
    // v3.2：入口卡按下时轻微回弹（0.98），与按钮同一套；graphicsLayer 只缩绘制层，不挤邻居。
    val interaction = remember { MutableInteractionSource() }
    val scale by rememberPressScale(interaction)
    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
            ),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(iconContainerColor),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(AppTheme.space.md))
            Column(Modifier.weight(1f)) {
                Text(text = title, style = texts.cardTitle)
                Spacer(Modifier.height(2.dp))
                Text(text = caption, style = texts.caption)
            }
            trailing?.invoke()
        }
    }
}

/**
 * 首页的三枚参考读数（v3.2）。三块独立卡片收成一条卡面上的数据带：
 * 同一张卡、两枚细分割线，标签在上、数值在下。它比三块等重的小卡安静，
 * 也让「1165」这类长值不再把标签挤成两行（旧版「今日待复习」在窄屏会折行）。
 * @param items 从左到右的 `数值 to 标签`
 */
@Composable
private fun MetricsStrip(items: List<Pair<String, String>>) {
    val colors = AppTheme.colors
    val texts = AppTheme.texts
    val border = remember(colors.divider) {
        BorderStroke(
            width = 1.dp,
            brush = Brush.verticalGradient(
                0f to colors.divider.copy(alpha = 0.90f),
                1f to colors.divider.copy(alpha = 0.30f),
            ),
        )
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AppTheme.radius.lg),
        color = colors.card,
        contentColor = colors.primaryText,
        border = border,
        shadowElevation = AppTheme.elevation.none,
    ) {
        Row(
            modifier = Modifier.padding(vertical = AppTheme.space.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, (value, label) ->
                if (index > 0) {
                    Box(
                        Modifier
                            .width(1.dp)
                            .height(38.dp)
                            .background(colors.divider.copy(alpha = 0.65f)),
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = AppTheme.space.sm),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(text = label, style = texts.caption, maxLines = 1)
                    Spacer(Modifier.height(AppTheme.space.xs))
                    Text(
                        text = value,
                        style = texts.statValue.copy(fontSize = 26.sp),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
