package com.studykit.ui.nav

import android.net.Uri
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.Icons.Outlined
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Create
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material3.Icon
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.studykit.ui.book.BookDetailScreen
import com.studykit.ui.book.BookEditScreen
import com.studykit.ui.book.BookShelfScreen
import com.studykit.ui.book.BookViewModel
import com.studykit.ui.book.ExcerptEditScreen
import com.studykit.ui.book.ExcerptReviewScreen
import com.studykit.ui.book.ChapterTestScreen
import com.studykit.ui.book.ReviewEditScreen
import com.studykit.ui.design.DesignEditorScreen
import com.studykit.ui.design.DesignHubScreen
import com.studykit.ui.design.DesignViewModel
import com.studykit.domain.design.DesignMode
import com.studykit.ui.bulkimport.BulkAction
import com.studykit.ui.bulkimport.BulkPasteScreen
import com.studykit.ui.bulkimport.ImportKind
import com.studykit.ui.bulkimport.ImportPreviewScreen
import com.studykit.ui.bulkimport.ImportResultScreen
import com.studykit.ui.bulkimport.ImportViewModel
import com.studykit.ui.bulkimport.routeOrNull
import com.studykit.ui.habit.ContractsScreen
import com.studykit.ui.habit.ContractsViewModel
import com.studykit.ui.habit.FocusScreen
import com.studykit.ui.habit.GlobalCalendarScreen
import com.studykit.ui.habit.GlobalCalendarViewModel
import com.studykit.ui.habit.HabitCalendarScreen
import com.studykit.ui.habit.HabitCreateScreen
import com.studykit.ui.habit.HabitListScreen
import com.studykit.ui.habit.HabitViewModel
import com.studykit.ui.habit.OrganizeScreen
import com.studykit.ui.material.glassContainerColor
import com.studykit.ui.material.glassSurface
import com.studykit.ui.material.rememberGlassStyle
import com.studykit.ui.mistake.MistakeCaptureScreen
import com.studykit.ui.mistake.MistakeDetailScreen
import com.studykit.ui.mistake.MistakeListScreen
import com.studykit.ui.mistake.MistakeViewModel
import com.studykit.ui.motion.MotionSpec
import com.studykit.ui.motion.rememberPressScale
import com.studykit.ui.settings.SettingsScreen
import com.studykit.ui.settings.SettingsViewModel
import com.studykit.ui.stats.StatsScreen
import com.studykit.ui.stats.StatsViewModel
import com.studykit.ui.study.CardStudyScreen
import com.studykit.ui.study.DictStoreScreen
import com.studykit.ui.study.DictStoreViewModel
import com.studykit.ui.study.ExamResultScreen
import com.studykit.ui.study.MockExamScreen
import com.studykit.ui.study.OcrReviewScreen
import com.studykit.ui.study.OcrReviewViewModel
import com.studykit.ui.study.QuestionCreateScreen
import com.studykit.ui.study.QuestionStoreScreen
import com.studykit.ui.study.QuestionStoreViewModel
import com.studykit.ui.study.QuizScreen
import com.studykit.ui.study.StudyHomeScreen
import com.studykit.ui.study.StudyViewModel
import com.studykit.ui.study.WordCreateScreen
import com.studykit.ui.study.WordListScreen
import com.studykit.ui.theme.AppTheme
import java.io.File
import kotlinx.coroutines.flow.StateFlow

/** 底部 Tab 定义 */
private sealed class Tab(val route: String, val label: String, val icon: ImageVector) {
    data object Study : Tab("study", "学习", Outlined.Create)
    data object Design : Tab("design", "计划", Icons.AutoMirrored.Outlined.List)
    data object Habit : Tab("habit", "习惯", Outlined.DateRange)
    data object Book : Tab("book", "读书", Outlined.Favorite)
    data object Mistake : Tab("mistake", "错题", Outlined.CheckCircle)
}

private val Tabs = listOf(Tab.Study, Tab.Design, Tab.Habit, Tab.Book, Tab.Mistake)

/**
 * 目的地路由是否落在这四个底部 Tab 之内。
 * `NavBackStackEntry.destination.route` 可空，这里显式收口，避免把 `String?` 直接丢进 `Set<String>.contains`。
 */
private fun Set<String>.isTabRoute(route: String?): Boolean = route != null && route in this

object HabitRoutes {
    const val LIST = "habit"
    const val CALENDAR = "habit/calendar/{habitId}"
    const val CALENDAR_GLOBAL = "habit/calendar-global"
    const val CREATE = "habit/create"

    /** 专注一场（v2.4 批次三）：全屏倒计时，分钟数写进该习惯当天 */
    const val FOCUS = "habit/focus/{habitId}"

    /** 自我契约（v2.4 批次五）：写下来，到期对账 */
    const val CONTRACTS = "habit/contracts"

    /** 整理页（v2.4 批次四）：分类 / 排序 / 归档 */
    const val ORGANIZE = "habit/organize"
    fun calendar(habitId: Long) = "habit/calendar/$habitId"
    fun focus(habitId: Long) = "habit/focus/$habitId"
}

object StudyRoutes {
    const val WORDS = "study/words"
    const val CARDS = "study/cards"
    const val QUIZ = "study/quiz"
    const val WORD_CREATE = "study/word/create"
    const val QUESTION_CREATE = "study/question/create"

    /** v3.8：OCR 待校对题目（低置信度/公式占位/结构化切题） */
    const val OCR_REVIEW = "study/ocr/review"

    /** 模考（v2.7 计划 B Task 13）：组卷作答 + 交卷后的成绩页两条路由 */
    const val MOCK_EXAM = "study/exam"
    const val EXAM_RESULT = "study/exam/result"

    /** 题库商店：按阶段下载题包，下载后仍进批量导入预览 */
    const val QUESTION_STORE = "study/question-store"

    /** 记忆看板：半衰期模型的三块图（未来量 / 持久度分布 / 遗忘曲线） */
    const val STATS = "study/stats"
}

/**
 * 学习设计：Tab 本身是模板/方案列表，编辑页是唯一的子路由。
 *
 * `planId = 0` 表示新建 —— 用 0 而不是可空参数，是因为 Navigation 的 Long 参数天然不支持 null，
 * 而 0 在 SQLite 自增主键里永远不会是合法 id（首行从 1 开始）。
 */
object DesignRoutes {
    const val EDITOR = "design/editor/{mode}/{planId}"
    fun editor(mode: DesignMode, planId: Long = 0L) = "design/editor/${mode.name}/$planId"
}

/** 在线词库商店（唯一需要联网的界面） */
object DictRoutes {
    const val STORE = "study/dict/store"
}

/** 设置页。入口只有学习页顶栏那一枚齿轮，所以不做子路由：三段内容同页滚动 */
object SettingsRoutes {
    const val SETTINGS = "settings"
}

object BookRoutes {
    const val DETAIL = "book/{bookId}"
    const val CREATE = "book/create"
    const val EDIT = "book/{bookId}/edit"
    const val EXCERPT_CREATE = "book/{bookId}/excerpt/create"
    const val EXCERPT_EDIT = "excerpt/{excerptId}"
    const val REVIEW_CREATE = "book/{bookId}/review/create"
    const val REVIEW_EDIT = "review/{reviewId}"
    /** 检索式书摘复习队列（v2.7 计划 B Task 18）：到期书摘的全局队列，从任意书详情进入 */
    const val EXCERPT_REVIEW = "book/excerpt-review"
    /** 章节自测（v2.7 计划 B Task 18）：绑定到某一本书 */
    const val CHAPTER_TEST = "book/{bookId}/chapter-test"
    fun detail(bookId: Long) = "book/$bookId"
    fun edit(bookId: Long) = "book/$bookId/edit"
    fun excerptCreate(bookId: Long) = "book/$bookId/excerpt/create"
    fun excerptEdit(excerptId: Long) = "excerpt/$excerptId"
    fun reviewCreate(bookId: Long) = "book/$bookId/review/create"
    fun reviewEdit(reviewId: Long) = "review/$reviewId"
    fun excerptReview() = "book/excerpt-review"
    fun chapterTest(bookId: Long) = "book/$bookId/chapter-test"
}

object MistakeRoutes {
    const val LIST = "mistake"
    const val DETAIL = "mistake/detail/{mistakeId}"
    // `auto` 只有分享收件会置真：拍照那条路不该被自动识别抢跑（用户往往正要自己敲标题）。
    // `subject`（v3.0-B T12）是考后「去拍这几道」带过去的那一科 —— 录入页据此预选学科，
    // 用户少点一次，也不会把数学的错题拍成英语。中文要 encode：查询串里放裸的汉字不可靠。
    const val CAPTURE = "mistake/capture?auto={auto}&subject={subject}"
    fun capture(fromShare: Boolean = false, subject: String = "") =
        "mistake/capture?auto=$fromShare&subject=${Uri.encode(subject)}"
    fun detail(mistakeId: Long) = "mistake/detail/$mistakeId"
}

/**
 * 批量导入三站：粘贴/选文件 → 预览 → 结果。
 * 预览与结果不带参数，是因为它们读的是同一个 [ImportViewModel] 里的 StateFlow ——
 * 把 3000 条塞进导航参数既会超 Binder 事务上限，也没意义。
 */
object ImportRoutes {
    const val PASTE = "import/paste/{kind}"
    const val PREVIEW = "import/preview"
    const val RESULT = "import/result"
    fun paste(kind: ImportKind) = "import/paste/${kind.name}"
}

/** 应用主导航：底部 4 Tab + 习惯/读书模块子路由 */
@Composable
fun AppNav(
    sharedImage: StateFlow<File?>,
    onSharedConsumed: () -> Unit,
) {
    val navController = rememberNavController()
    // 减弱动效也约束页面转场与底栏选中缩放，不能只停掉按钮回弹。
    val reduceMotion = AppTheme.settings.reduceMotion
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = Tabs.any { it.route == currentRoute }
    val tabRoutes = remember { Tabs.map { it.route }.toSet() }
    val habitViewModel: HabitViewModel = viewModel()
    val contractsViewModel: ContractsViewModel = viewModel()
    val globalCalendarViewModel: GlobalCalendarViewModel = viewModel()
    val bookViewModel: BookViewModel = viewModel()
    val studyViewModel: StudyViewModel = viewModel()
    val designViewModel: DesignViewModel = viewModel()
    val mistakeViewModel: MistakeViewModel = viewModel()
    val importViewModel: ImportViewModel = viewModel()
    val dictStoreViewModel: DictStoreViewModel = viewModel()
    val statsViewModel: StatsViewModel = viewModel()
    val settingsViewModel: SettingsViewModel = viewModel()

    // 分享进来的图走错题录入页既有的 pendingCapture 通道（与拍照同一条路，页面零分支）。
    // 先 onSharedConsumed 再 navigate：顺序反了的话，转屏重建组合时会再跳一次录入页。
    val shared by sharedImage.collectAsStateWithLifecycle()
    LaunchedEffect(shared) {
        if (shared != null) {
            mistakeViewModel.setPendingCapture(shared)
            onSharedConsumed()
            navController.navigate(MistakeRoutes.capture(fromShare = true)) { launchSingleTop = true }
        }
    }

    // ── 边到边与键盘（终审 I11 / 波 4 项 2）────────────────────────────────
    // `MainActivity.enableEdgeToEdge()` + targetSdk 35 ⇒ 内容绘制在系统栏之下，insets 全部
    // 由 Compose 侧消费。改动前全仓碰 insets 的只有下面那一枚 `Modifier.padding(innerPadding)`
    // （`grep imePadding|safeDrawingPadding|windowInsetsPadding|consumeWindowInsets|
    // statusBarsPadding|navigationBarsPadding` 在改动前只命中 AppNav 的 Scaffold 本身），
    // 页面一侧从来没有第二处补偿 —— 所以「谁消费键盘」只需要在这一层说死。
    //
    // 结论：**键盘的唯一消费者就是这里的 `innerPadding`**，理由是 Compose insets 的传播规则：
    // 1. Material3 `Scaffold` 的默认 `contentWindowInsets` 是 `WindowInsets.safeDrawing`，
    //    而 safeDrawing = systemBars ∪ displayCutout ∪ captionBar ∪ **ime** ——
    //    键盘高度本就已经算进 `innerPadding.bottom`（有底栏时是 bottomBarHeight +
    //    max(safeDrawing.bottom − bottomBarHeight, 0)，键盘高出底栏的部分照样落进来）；
    // 2. `Modifier.padding(innerPadding)` 是**普通布局留白**，不 `consumeWindowInsets`，
    //    所以下游读到的 `LocalWindowInsets` 仍是满的 —— 在这之上再叠一枚 `.imePadding()`
    //    等于把同一段键盘高度补**两次**（本波真按这个写法提过：NavHost 可用高度被啃掉约两个
    //    键盘，表单页直接塌成一条），brief 的「保留 padding(innerPadding) 再叠 imePadding」
    //    按字面执行是个回归，不是修复；
    // 3. 曾想把 Scaffold 口径收窄成「不含 ime」再交给 `.imePadding()` 独占，本版
    //    Compose Foundation 没有 `WindowInsets.padding` 这个成员（CI 两次编译报错：
    //    先 "Function invocation 'padding(...)' expected"，改成调用后又只剩 `Modifier.padding`
    //    的候选），而 `safeDrawing` 这条路径既编译确定、又额外带住 captionBar（桌面/自由窗口）。
    //
    // 于是这里把默认值**显式写出来**：它不再是一句 Material3 的隐式默认，而是本仓的一条约定 ——
    // 七张表单页（单词/题目/习惯/书/摘录/评述录入 + 错题拍照）的键盘补偿只有这一处，
    // 页面内不得再补 `.imePadding()` / `.safeDrawingPadding()`。各页根 `Column` 本来就是
    // `verticalScroll`，NavHost 一缩就能滚到保存按钮。
    // 全屏底纹（v3.2）：从顶部卡片色淡淡过渡到页面底色，给所有屏一层"光从上方来"的空气感。
    // Scaffold 自身透明，底纹由这一层画；各页面不铺不透明背景，所以转场时也不会出现一道底色缝。
    val backdrop = AppTheme.colors
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to backdrop.card.copy(alpha = 0.72f),
                    0.30f to backdrop.background,
                    1f to backdrop.background,
                ),
            ),
    ) {
    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            if (showBottomBar) {
                AppBottomBar(
                    currentRoute = currentRoute,
                    onTabSelected = { tab ->
                        navController.navigate(tab.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                )
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Tab.Study.route,
            // 系统栏 / 刘海 / 底栏 / 键盘全部由上面 Scaffold 的 `innerPadding` 一处补偿，
            // 这里只做那一层留白 —— 再补一枚 `.imePadding()` 就是双份键盘高度（波 4 踩过）。
            modifier = Modifier.padding(innerPadding),
            // Tab 之间只做淡入淡出（无方向语义），且成对走 MotionSpec.fadeEnter/fadeExit，
            // 不再在这里裸写 `fadeIn(tween(...))`；进入子页 = 新页自右侧推入、当前页向左让位，
            // 返回 = 当前页向右滑出、上一页自左侧滑入（见 MotionSpec.navPopExit / navPopEnter）。
            // 判定入/退场两端都取自同一个 `Tabs` 列表，新增 Tab 时不必再改转场。
            enterTransition = {
                if (reduceMotion || tabRoutes.isTabRoute(targetState.destination.route)) {
                    MotionSpec.fadeEnter(if (reduceMotion) 1 else MotionSpec.FadeMs)
                } else {
                    MotionSpec.navEnter()
                }
            },
            exitTransition = {
                if (reduceMotion || tabRoutes.isTabRoute(initialState.destination.route)) {
                    MotionSpec.fadeExit(if (reduceMotion) 1 else MotionSpec.FadeMs)
                } else {
                    MotionSpec.navExit()
                }
            },
            popEnterTransition = {
                if (reduceMotion || tabRoutes.isTabRoute(targetState.destination.route)) {
                    MotionSpec.fadeEnter(if (reduceMotion) 1 else MotionSpec.FadeMs)
                } else {
                    MotionSpec.navPopEnter()
                }
            },
            popExitTransition = {
                if (reduceMotion || tabRoutes.isTabRoute(initialState.destination.route)) {
                    MotionSpec.fadeExit(if (reduceMotion) 1 else MotionSpec.FadeMs)
                } else {
                    MotionSpec.navPopExit()
                }
            },
        ) {
            // 子页 navigate 一律带 `launchSingleTop = true`（终审波 4）：这些入口都是
            // 「按钮 → 推一层」的手势，连点两下在没有该 flag 时会把同一个 route 压两份，
            // 用户按第一次返回只弹掉重复的那层，看起来就像「返回键没反应」。
            // Tab 切换那两处（下方的 onOpenMistakes 与 AppBottomBar 的 onTabSelected）本来就有，
            // 这里照同一写法补齐；带参数的子页（书/错题/习惯详情）同样只与**同参数**的栈顶合并，
            // 先 A 后 B 仍各占一层，不影响波 2 修的「写错目标行」。
            composable(Tab.Study.route) {
                StudyHomeScreen(
                    viewModel = studyViewModel,
                    importViewModel = importViewModel,
                    onOpenWords = {
                        navController.navigate(StudyRoutes.WORDS) { launchSingleTop = true }
                    },
                    onStartQuiz = {
                        studyViewModel.resetQuiz()
                        navController.navigate(StudyRoutes.QUIZ) { launchSingleTop = true }
                    },
                    onOpenMockExam = {
                        // v3.0-B T11：进模考不再先 `resetMockExam()`（那等于每次进页面都把
                        // 没交的那一卷作废）。改问库里有没有续得上的卷：有就恢复成**暂停**态
                        // （R6：绝不替用户把钟偷偷跑起来），没有才回到学科选择。
                        studyViewModel.loadActiveMockSession()
                        navController.navigate(StudyRoutes.MOCK_EXAM) { launchSingleTop = true }
                    },
                    onOpenMistakes = {
                        navController.navigate(Tab.Mistake.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onAddQuestion = {
                        navController.navigate(StudyRoutes.QUESTION_CREATE) { launchSingleTop = true }
                    },
                    onBulkImportQuestions = {
                        navController.navigate(ImportRoutes.paste(ImportKind.QUESTION)) { launchSingleTop = true }
                    },
                    onOpenStats = {
                        navController.navigate(StudyRoutes.STATS) { launchSingleTop = true }
                    },
                    onOpenSettings = {
                        navController.navigate(SettingsRoutes.SETTINGS) { launchSingleTop = true }
                    },
                    onOpenOcrReview = {
                        navController.navigate(StudyRoutes.OCR_REVIEW) { launchSingleTop = true }
                    },
                    // task-7 A：空词库时「去装四级词书」→ 现有词书商店（不新开网络通道）
                    onOpenDictStore = {
                        navController.navigate(DictRoutes.STORE) { launchSingleTop = true }
                    },
                    // 录入菜单：路由项都由决策表给出既有目的地（`BulkEntryTest` 钉着），这里只负责 navigate
                    onNavigate = { path ->
                        navController.navigate(path) { launchSingleTop = true }
                    },
                    // 拍照录题跳过粘贴页：OCR 出来的文本已在 plan 里，直接进预览（口径同截图取词）
                    onPreviewImport = {
                        navController.navigate(ImportRoutes.PREVIEW) { launchSingleTop = true }
                    },
                    // 解析不出「题干|选项|答案」：文字已写进题库草稿，这里只把题库编辑页推上来，
                    // 不再自动跳错题本（非选择题同样适用）。
                    onPhotoNeedsFormatting = {
                        navController.navigate(ImportRoutes.paste(ImportKind.QUESTION)) {
                            launchSingleTop = true
                        }
                    },
                )
            }
            composable(Tab.Design.route) {
                DesignHubScreen(
                    viewModel = designViewModel,
                    onNewPlan = { mode ->
                        navController.navigate(DesignRoutes.editor(mode)) { launchSingleTop = true }
                    },
                    onOpenPlan = { plan ->
                        // 认不出模板就留在列表里只读；绝不拿一个默认模板去覆盖旧方案。
                        DesignMode.fromStorage(plan.mode)?.let { mode ->
                            navController.navigate(DesignRoutes.editor(mode, plan.id)) {
                                launchSingleTop = true
                            }
                        }
                    },
                )
            }
            composable(
                route = DesignRoutes.EDITOR,
                arguments = listOf(
                    navArgument("mode") { type = NavType.StringType },
                    navArgument("planId") { type = NavType.LongType; defaultValue = 0L },
                ),
            ) { entry ->
                val mode = DesignMode.fromStorage(entry.arguments?.getString("mode"))
                    ?: DesignMode.FEYNMAN
                val planId = entry.arguments?.getLong("planId")?.takeIf { it > 0L }
                DesignEditorScreen(
                    viewModel = designViewModel,
                    mode = mode,
                    planId = planId,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(Tab.Habit.route) {
                HabitListScreen(
                    viewModel = habitViewModel,
                    onOpenHabit = { habitId ->
                        navController.navigate(HabitRoutes.calendar(habitId)) { launchSingleTop = true }
                    },
                    onFocusHabit = { habitId ->
                        navController.navigate(HabitRoutes.focus(habitId)) { launchSingleTop = true }
                    },
                    onAddClick = {
                        navController.navigate(HabitRoutes.CREATE) { launchSingleTop = true }
                    },
                    onOpenCalendar = {
                        navController.navigate(HabitRoutes.CALENDAR_GLOBAL) { launchSingleTop = true }
                    },
                    onOpenContracts = {
                        navController.navigate(HabitRoutes.CONTRACTS) { launchSingleTop = true }
                    },
                    onOpenOrganize = {
                        navController.navigate(HabitRoutes.ORGANIZE) { launchSingleTop = true }
                    },
                )
            }
            composable(Tab.Book.route) {
                BookShelfScreen(
                    viewModel = bookViewModel,
                    onOpenBook = { bookId ->
                        navController.navigate(BookRoutes.detail(bookId)) { launchSingleTop = true }
                    },
                    onAddClick = {
                        navController.navigate(BookRoutes.CREATE) { launchSingleTop = true }
                    },
                )
            }
            composable(Tab.Mistake.route) {
                MistakeListScreen(
                    viewModel = mistakeViewModel,
                    onOpenDetail = { id ->
                        navController.navigate(MistakeRoutes.detail(id)) { launchSingleTop = true }
                    },
                    onOpenCapture = {
                        navController.navigate(MistakeRoutes.capture()) { launchSingleTop = true }
                    },
                )
            }

            composable(
                route = HabitRoutes.CALENDAR,
                arguments = listOf(navArgument("habitId") { type = NavType.LongType }),
            ) { entry ->
                HabitCalendarScreen(
                    habitId = entry.arguments?.getLong("habitId") ?: 0L,
                    viewModel = habitViewModel,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(HabitRoutes.CALENDAR_GLOBAL) {
                GlobalCalendarScreen(
                    viewModel = globalCalendarViewModel,
                    habitViewModel = habitViewModel,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(HabitRoutes.CONTRACTS) {
                ContractsScreen(
                    viewModel = contractsViewModel,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(HabitRoutes.ORGANIZE) {
                OrganizeScreen(
                    viewModel = habitViewModel,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(HabitRoutes.CREATE) {
                HabitCreateScreen(
                    viewModel = habitViewModel,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = HabitRoutes.FOCUS,
                arguments = listOf(navArgument("habitId") { type = NavType.LongType }),
            ) { entry ->
                FocusScreen(
                    habitId = entry.arguments?.getLong("habitId") ?: 0L,
                    viewModel = habitViewModel,
                    onExit = { navController.popBackStack() },
                )
            }

            // ── 学习模块子路由 ──────────────────────────────────────
            composable(StudyRoutes.WORDS) {
                WordListScreen(
                    viewModel = studyViewModel,
                    importViewModel = importViewModel,
                    onBack = { navController.popBackStack() },
                    onStartStudy = {
                        studyViewModel.startCardSession()
                        navController.navigate(StudyRoutes.CARDS) { launchSingleTop = true }
                    },
                    onBulkImport = {
                        // 目的地上收到决策表：与录入菜单里那一项同一个串，两边不会各走各的路
                        BulkAction.WORD_BULK.routeOrNull()?.let {
                            navController.navigate(it) { launchSingleTop = true }
                        }
                    },
                    // 截图取词跳过粘贴页：OCR 出来的文本已经在 plan 里，直接进预览
                    onPreviewImport = {
                        navController.navigate(ImportRoutes.PREVIEW) { launchSingleTop = true }
                    },
                    onOpenDict = {
                        navController.navigate(DictRoutes.STORE) { launchSingleTop = true }
                    },
                )
            }
            composable(StudyRoutes.CARDS) {
                CardStudyScreen(
                    viewModel = studyViewModel,
                    onBack = { navController.popBackStack() },
                    onAddWord = {
                        navController.navigate(StudyRoutes.WORD_CREATE) { launchSingleTop = true }
                    },
                )
            }
            composable(StudyRoutes.QUIZ) {
                QuizScreen(
                    viewModel = studyViewModel,
                    importViewModel = importViewModel,
                    onBack = { navController.popBackStack() },
                    onNavigate = { path ->
                        navController.navigate(path) { launchSingleTop = true }
                    },
                    onPreviewImport = {
                        navController.navigate(ImportRoutes.PREVIEW) { launchSingleTop = true }
                    },
                    // 同上：题库练习页解析不出分列时，文字进题库编辑页，不自动切错题本。
                    onPhotoNeedsFormatting = {
                        navController.navigate(ImportRoutes.paste(ImportKind.QUESTION)) {
                            launchSingleTop = true
                        }
                    },
                    onOpenStore = {
                        navController.navigate(StudyRoutes.QUESTION_STORE) { launchSingleTop = true }
                    },
                )
            }
            composable(StudyRoutes.QUESTION_STORE) {
                // v3.5：商店的 VM 收在路由内，而不是根部。它在 init 里订阅「本机题量」的 Flow，
                // 挂在根部等于整个进程生命周期都在订阅、冷启动就打开一次库；收进路由后离开商店就随回退栈销毁。
                val storeViewModel: QuestionStoreViewModel = viewModel()
                QuestionStoreScreen(
                    viewModel = storeViewModel,
                    importViewModel = importViewModel,
                    onBack = { navController.popBackStack() },
                    onPreview = {
                        navController.navigate(ImportRoutes.PREVIEW) { launchSingleTop = true }
                    },
                )
            }
            composable(StudyRoutes.MOCK_EXAM) {
                MockExamScreen(
                    viewModel = studyViewModel,
                    onBack = { navController.popBackStack() },
                    // 交卷之后才跳成绩页：submitMockExam 已在 VM 里同步置好 submitted/results
                    onSubmitted = {
                        navController.navigate(StudyRoutes.EXAM_RESULT) { launchSingleTop = true }
                    },
                )
            }
            composable(StudyRoutes.EXAM_RESULT) {
                ExamResultScreen(
                    viewModel = studyViewModel,
                    onBack = {
                        studyViewModel.resetMockExam()
                        navController.popBackStack()
                    },
                    // 考后「去拍这几道」（v3.0-B T12，文档 L1897）：带着答错那些题的学科去录入页，
                    // 那一科已经替用户选好。模考会话的状态留在 VM 里，回来时仍在。
                    onGoCapture = { subject ->
                        navController.navigate(MistakeRoutes.capture(fromShare = false, subject = subject)) {
                            launchSingleTop = true
                        }
                    },
                )
            }
            composable(StudyRoutes.WORD_CREATE) {
                WordCreateScreen(
                    viewModel = studyViewModel,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(StudyRoutes.QUESTION_CREATE) {
                QuestionCreateScreen(
                    viewModel = studyViewModel,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(StudyRoutes.OCR_REVIEW) {
                val reviewViewModel: OcrReviewViewModel = viewModel()
                OcrReviewScreen(
                    viewModel = reviewViewModel,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(DictRoutes.STORE) {
                DictStoreScreen(
                    viewModel = dictStoreViewModel,
                    importViewModel = importViewModel,
                    onBack = { navController.popBackStack() },
                    // 下载完直接进预览：商店不碰 words 表，判重与坏行处理只有一套实现
                    onPreview = { navController.navigate(ImportRoutes.PREVIEW) { launchSingleTop = true } },
                )
            }

            composable(StudyRoutes.STATS) {
                StatsScreen(
                    viewModel = statsViewModel,
                    onBack = { navController.popBackStack() },
                )
            }

            composable(SettingsRoutes.SETTINGS) {
                SettingsScreen(
                    viewModel = settingsViewModel,
                    onBack = { navController.popBackStack() },
                )
            }

            // ── 批量导入（粘贴 / 选文件 → 预览 → 结果）──────────────────
            composable(
                route = ImportRoutes.PASTE,
                arguments = listOf(navArgument("kind") { type = NavType.StringType }),
            ) { entry ->
                // 认不出的 kind 退回 WORD 而不是抛：路由串可能来自深链，崩在这里不值当
                val kind = entry.arguments?.getString("kind")
                    ?.let { ImportKind.fromRoute(it) }
                    ?: ImportKind.WORD
                BulkPasteScreen(
                    viewModel = importViewModel,
                    kind = kind,
                    onBack = { navController.popBackStack() },
                    onPreview = { navController.navigate(ImportRoutes.PREVIEW) { launchSingleTop = true } },
                    onOpenSettings = {
                        navController.navigate(SettingsRoutes.SETTINGS) { launchSingleTop = true }
                    },
                )
            }
            composable(ImportRoutes.PREVIEW) {
                ImportPreviewScreen(
                    viewModel = importViewModel,
                    kindLabel = "结果",
                    onBack = { navController.popBackStack() },
                    // onSubmit 是「写成功之后」的回调，不是点击即跳：写失败时停在预览页并留下原因
                    onSubmit = { navController.navigate(ImportRoutes.RESULT) { launchSingleTop = true } },
                )
            }
            composable(ImportRoutes.RESULT) {
                val importState by importViewModel.state.collectAsStateWithLifecycle()
                // Bug A（显示源）：只取本次成功的 outcome，绝不为 null 伪造 ImportOutcome(0)——见 importResultOutcomeFor。
                // Bug B（导航落点）：退出交给 popBackOutOfImportFlow。在线词库 / 截图取词那条返回栈里没有 paste，
                //   原先写死 popBackStack(PASTE) 是空操作、把人困在结果页；现在无论哪条入口都能落到进入导入流之前那一屏。
                // 退出不再调 importViewModel.reset()：它会清空这条共享 StateFlow 的 outcome，结果页仍挂在组合里时就渲染成
                //   「成功导入 0」；而下次进导入流本来就会 loadPlan 重置，这里重置既冗余又是 Bug A 的成因。
                when (val outcome = importResultOutcomeFor(importState)) {
                    null -> LaunchedEffect(Unit) { popBackOutOfImportFlow(navController, inclusive = true) }
                    else -> ImportResultScreen(
                        outcome = outcome,
                        onDone = { popBackOutOfImportFlow(navController, inclusive = true) },
                        onReviewRejected = { popBackOutOfImportFlow(navController, inclusive = false) },
                    )
                }
            }

            // ── 错题模块子路由 ──────────────────────────────────
            composable(
                route = MistakeRoutes.DETAIL,
                arguments = listOf(navArgument("mistakeId") { type = NavType.LongType }),
            ) { entry ->
                val mistakeId = entry.arguments?.getLong("mistakeId") ?: 0L
                // `openDetail` 不在这里发：发在 entry 里时本页首帧读到的仍是上一道错题的 detail，
                // 用户却在 B 的 route 上，此时任何写动作都会落到 A（终审 C1）。
                // 现在只把 route 上的 id 交下去，页面自己用它当渲染与动作的准绳。
                MistakeDetailScreen(
                    viewModel = mistakeViewModel,
                    mistakeId = mistakeId,
                    // 仅当本 entry 仍是栈顶时才 pop：详情页「标记掌握」的弹跳会在 popExit 的 280ms 里
                    // 继续留在组合中，若期间用户已用系统返回/手势返回，无脑 popBackStack 会连列表页
                    // 一起弹掉（多弹一层，落到「学习」）。页面侧另有一道一次性门（leaveOnce），
                    // 这条兜底管的是不走页面 lambda 的那类返回。
                    onBack = {
                        if (navController.currentBackStackEntry == entry) navController.popBackStack()
                    },
                )
            }
            composable(
                route = MistakeRoutes.CAPTURE,
                arguments = listOf(
                    navArgument("auto") { type = NavType.BoolType; defaultValue = false },
                    // v3.0-B T12：考后「去拍这几道」把那一科带过来，录入页预选学科
                    navArgument("subject") { type = NavType.StringType; defaultValue = "" },
                ),
            ) { entry ->
                MistakeCaptureScreen(
                    viewModel = mistakeViewModel,
                    autoExtract = entry.arguments?.getBoolean("auto") ?: false,
                    initialSubject = entry.arguments?.getString("subject").orEmpty(),
                    onBack = { navController.popBackStack() },
                    onSaved = { navController.popBackStack() },
                )
            }

            // ── 读书模块子路由 ──────────────────────────────────────
            composable(
                route = BookRoutes.DETAIL,
                arguments = listOf(navArgument("bookId") { type = NavType.LongType }),
            ) { entry ->
                BookDetailScreen(
                    bookId = entry.arguments?.getLong("bookId") ?: 0L,
                    viewModel = bookViewModel,
                    onBack = { navController.popBackStack() },
                    onEditBook = { bookId ->
                        navController.navigate(BookRoutes.edit(bookId)) { launchSingleTop = true }
                    },
                    onAddExcerpt = { bookId ->
                        navController.navigate(BookRoutes.excerptCreate(bookId)) { launchSingleTop = true }
                    },
                    onEditExcerpt = { excerptId ->
                        navController.navigate(BookRoutes.excerptEdit(excerptId)) { launchSingleTop = true }
                    },
                    onAddReview = { bookId ->
                        navController.navigate(BookRoutes.reviewCreate(bookId)) { launchSingleTop = true }
                    },
                    onEditReview = { reviewId ->
                        navController.navigate(BookRoutes.reviewEdit(reviewId)) { launchSingleTop = true }
                    },
                    onReviewExcerpts = { _ ->
                        navController.navigate(BookRoutes.excerptReview()) { launchSingleTop = true }
                    },
                    onChapterTest = { bookId ->
                        navController.navigate(BookRoutes.chapterTest(bookId)) { launchSingleTop = true }
                    },
                )
            }
            composable(BookRoutes.CREATE) {
                BookEditScreen(
                    bookId = null,
                    viewModel = bookViewModel,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = BookRoutes.EDIT,
                arguments = listOf(navArgument("bookId") { type = NavType.LongType }),
            ) { entry ->
                BookEditScreen(
                    bookId = entry.arguments?.getLong("bookId") ?: 0L,
                    viewModel = bookViewModel,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = BookRoutes.EXCERPT_CREATE,
                arguments = listOf(navArgument("bookId") { type = NavType.LongType }),
            ) { entry ->
                ExcerptEditScreen(
                    excerptId = null,
                    bookId = entry.arguments?.getLong("bookId") ?: 0L,
                    viewModel = bookViewModel,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = BookRoutes.EXCERPT_EDIT,
                arguments = listOf(navArgument("excerptId") { type = NavType.LongType }),
            ) { entry ->
                ExcerptEditScreen(
                    excerptId = entry.arguments?.getLong("excerptId") ?: 0L,
                    bookId = null,
                    viewModel = bookViewModel,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = BookRoutes.REVIEW_CREATE,
                arguments = listOf(navArgument("bookId") { type = NavType.LongType }),
            ) { entry ->
                ReviewEditScreen(
                    reviewId = null,
                    bookId = entry.arguments?.getLong("bookId") ?: 0L,
                    viewModel = bookViewModel,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = BookRoutes.REVIEW_EDIT,
                arguments = listOf(navArgument("reviewId") { type = NavType.LongType }),
            ) { entry ->
                ReviewEditScreen(
                    reviewId = entry.arguments?.getLong("reviewId") ?: 0L,
                    bookId = null,
                    viewModel = bookViewModel,
                    onBack = { navController.popBackStack() },
                )
            }

            // ── v2.7 计划 B Task 18：检索式书摘复习 + 章节自测（附在读书子路由末尾，最小附加）──
            // 复习队列是全局的（到期书摘不分哪本书），所以 EXCERPT_REVIEW 不带参数；
            // 章节自测绑定单书，走 {bookId}。
            composable(BookRoutes.EXCERPT_REVIEW) {
                ExcerptReviewScreen(
                    viewModel = bookViewModel,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = BookRoutes.CHAPTER_TEST,
                arguments = listOf(navArgument("bookId") { type = NavType.LongType }),
            ) { entry ->
                ChapterTestScreen(
                    bookId = entry.arguments?.getLong("bookId") ?: 0L,
                    viewModel = bookViewModel,
                    onBack = { navController.popBackStack() },
                )
            }
        }
    }
    }
}

@Composable
private fun AppBottomBar(
    currentRoute: String?,
    onTabSelected: (Tab) -> Unit,
) {
    val colors = AppTheme.colors
    val texts = AppTheme.texts
    val glass = rememberGlassStyle()
    val shape = remember {
        RoundedCornerShape(
            topStart = AppTheme.radius.lg,
            topEnd = AppTheme.radius.lg,
            bottomStart = 0.dp,
            bottomEnd = 0.dp,
        )
    }
    // tonalElevation = 0：Material3 会按容器色做色调叠加，置 0 才能让 card 原色呈现。
    // 玻璃开着时 containerColor 退成透明，那层底由 glassSurface 自己画（见 glassContainerColor）。
    // v3.2 起没有流动亮带：底栏只是一片中性烟熏玻璃 + 顶部一道白切割边。
    NavigationBar(
        // 一层很轻的投影把底栏从滚动内容上托起来；夜间几乎看不见，白天靠它和纸面分开。
        modifier = Modifier
            .shadow(elevation = 10.dp, shape = shape, clip = false)
            .glassSurface(style = glass, shape = shape),
        containerColor = glassContainerColor(),
        tonalElevation = 0.dp,
    ) {
        Tabs.forEach { tab ->
            val selected = currentRoute == tab.route
            val interaction = remember(tab) { MutableInteractionSource() }
            // pressScale 是 @Composable，只能在 item 组合层取值；graphicsLayer 块非组合，故在里面只读 State
            val scale by rememberPressScale(interaction)
            // v3.17：选中 Tab 的图标轻微放大，和按下回弹叠乘；未选中保持原尺寸。
            val selectedScale by animateFloatAsState(
                targetValue = if (selected && !AppTheme.settings.reduceMotion) 1.08f else 1f,
                animationSpec = MotionSpec.flip,
                label = "tabSelectedScale",
            )
            NavigationBarItem(
                selected = selected,
                onClick = { onTabSelected(tab) },
                interactionSource = interaction,
                icon = {
                    Icon(
                        imageVector = tab.icon,
                        // `contentDescription = null`：这一项**同时**有图标和 `label = Text(tab.label)`，
                        // 二者被合并进同一个语义节点。这里再给 tab.label 就等于念两遍「学习 学习」
                        // （终审 I9；T5 起就挂着这条 carry，本波落地）。图标纯装饰，文字那份即等价朗读。
                        contentDescription = null,
                        modifier = Modifier.graphicsLayer {
                            scaleX = scale * selectedScale
                            scaleY = scale * selectedScale
                        },
                    )
                },
                label = { Text(text = tab.label, style = texts.caption) },
                colors = NavigationBarItemDefaults.colors(
                    // 图标是非文本元素（3:1 达标）；文案按 T1 裁定走 accentInk，
                    // accent 在 card 上只有 3.04:1，撑不起 13sp 文本 AA。
                    selectedIconColor = colors.accentInk,
                    selectedTextColor = colors.accentInk,
                    unselectedIconColor = colors.secondaryText,
                    unselectedTextColor = colors.secondaryText,
                    // v3.2：选中态从一整枚高饱和青胶囊收成一枚 10% 的柔底 ——
                    // 夜间底栏上那枚亮胶囊曾经是整屏最抢眼的东西，比主行动还亮。
                    indicatorColor = colors.accent.copy(alpha = 0.10f),
                ),
            )
        }
    }
}
