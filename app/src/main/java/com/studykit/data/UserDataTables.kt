package com.studykit.data

import androidx.room.withTransaction

/**
 * 用户学习数据的表清单：**唯一事实来源**。
 *
 * ## 为什么要收在一处
 *
 * 「清除学习数据」以前是在 ViewModel 里手写一列 `DELETE`。每加一张表（v7 的
 * `mistake_redos` / `chapter_tests`、v8 的 `review_log` / `param_snapshots`、
 * v9 的 `mock_sessions`、v12 的 `design_plans`、v14 的 `ocr_corrections`、
 * v15 的 `daily_sign_ins`……）都得记得回来补一行——漏掉的表现不是报错，而是
 * 「清完还看得到旧数据 / 旧契约 / 旧签到」，比清库失败更难查。清单放在这里之后：
 *
 * 1. 清库只遍历 [ALL]，新增表只改这一处；
 * 2. `UserDataClearTest` 直接拿 Room 实际建出来的表名对照 [ALL]，**新表若忘了登记，
 *    测试会红**（而不是等用户发现没清干净）；
 * 3. 备份/统计若也要枚举表，同样从这里取，不再出现第二份名单。
 *
 * ## 边界
 *
 * [ALL] 只含**用户学习数据**。`app_settings` 明确不属于学习数据：清除学习数据与
 * 「恢复默认设置」是两个动作，前者不能顺手把主题、目标、考试日期一起清掉。
 * Room 内部的 `room_master_table` / `android_metadata` / `sqlite_*` 也不是。
 *
 * ## 顺序
 *
 * 父表在前、子表在后（`words` → `word_reviews`、`questions` → `practice_records`、
 * `mistakes` → `mistake_redos`、`habits` → `check_ins`、`books` → `excerpts` /
 * `book_reviews` / `chapter_tests`）。外键开着时删父表会级联删子表，顺序本身不是
 * 正确性前提，但按这个顺序删，日志与「删到哪一步失败」都最容易读。
 */
object UserDataTables {

    /** 全部用户学习数据表（不含 `app_settings` 与 Room 内部表） */
    val ALL: List<String> = listOf(
        "words",
        "word_reviews",
        "questions",
        "practice_records",
        "mistakes",
        "mistake_redos",
        "habits",
        "check_ins",
        "contracts",
        "books",
        "excerpts",
        "book_reviews",
        "chapter_tests",
        "word_lists",
        "review_log",
        "param_snapshots",
        "mock_sessions",
        "design_plans",
        "ocr_corrections",
        "daily_sign_ins",
    )

    /** 明确保留、不属于用户学习数据的表；与 [ALL] 一起构成完整的 Room 表清单 */
    val NON_USER_TABLES: List<String> = listOf("app_settings")

    /**
     * 在一个事务里清空 [ALL]，**一张不多、一张不少**。
     *
     * 走裸 `DELETE` 而不是各 DAO 的 `deleteAll()`：`review_log` / `param_snapshots` /
     * `mock_sessions` / `design_plans` / `mistake_redos` / `chapter_tests` 这几张
     * 本来就没有 deleteAll（有的是 append-only 的刻意约束）。给它们各加一个公开的
     * 「清空」DAO，等于把「能删历史」这件事铺到业务层；收在这一个入口里，删除能力只
     * 服务于「清除学习数据」这一条用户显式确认过的路径。
     *
     * 事务由 [AppDatabase.withTransaction] 提供：中途任何一条失败都整体回滚，
     * 不会出现「词删了、错题还在」的半清状态。图片文件**不在**这里删——磁盘操作
     * 必须在事务外、且调用方先读出路径（见 `SettingsViewModel.clearBusinessData`）。
     */
    suspend fun clearAll(db: AppDatabase) {
        db.withTransaction {
            val writable = db.openHelper.writableDatabase
            for (table in ALL) {
                writable.execSQL("DELETE FROM `$table`")
            }
        }
    }
}
