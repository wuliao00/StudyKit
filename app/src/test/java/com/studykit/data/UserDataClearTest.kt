package com.studykit.data

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.studykit.data.entity.AppSetting
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 「清除学习数据」的覆盖性测试（P0 数据安全）。
 *
 * ## 为什么不是逐条 DAO 的 deleteAll 测试
 *
 * 这次要防的缺陷是**清单漏表**：v7 之后新增的 `mistake_redos` / `chapter_tests` /
 * `review_log` / `param_snapshots` / `mock_sessions` / `design_plans` /
 * `ocr_corrections` / `daily_sign_ins` 都没被清。逐条测 DAO 只会证明「写了的那几条能删」，
 * 漏掉的那几张永远没有测试会指向它们。
 *
 * 所以这里从两头夹：
 * 1. [UserDataTables.ALL] 必须与 Room **实际建出来的表**（同进程 in-memory 库的 sqlite_master）
 *    完全一致 —— 以后加表只改实体、不改清单，这条会红；
 * 2. 给每张用户表真插一行，调 [UserDataTables.clearAll]（就是 `SettingsViewModel.clearBusinessData`
 *    调的那一个函数），再逐表 COUNT(*)=0，并核对 `app_settings` 原样保留。
 *
 * 第二段里的 INSERT 由 `PRAGMA table_info` / `PRAGMA foreign_key_list` 现算：不手写 20 条
 * 列清单，否则新加列时测试自己先编译不过，反而挡不住「漏表」这个真问题。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UserDataClearTest {

    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `用户数据清单与 Room 实际建出的表完全一致`() {
        val actual = roomTables() - INTERNAL_TABLES
        val declared = (UserDataTables.ALL + UserDataTables.NON_USER_TABLES).toSet()
        assertEquals(
            "Room 建出的表与 UserDataTables 清单不一致：新增表必须登记进 ALL（或显式列进 NON_USER_TABLES），" +
                "否则「清除学习数据」会静默漏掉它",
            actual,
            declared,
        )
        assertTrue(
            "app_settings 是设置，不是学习数据：清除学习数据不得清它",
            "app_settings" !in UserDataTables.ALL,
        )
        assertEquals(
            "清单里不得有重复表名（重复 DELETE 不致命，但说明名单已经乱了）",
            UserDataTables.ALL.size,
            UserDataTables.ALL.toSet().size,
        )
    }

    @Test
    fun `每张用户表各插一行_清除后全部为空且设置原样`() = runBlocking {
        // 设置先写两行，清库后必须逐字未变（键、值、updated_at 都不许动）
        val settingsBefore = listOf(
            AppSetting("themeMode", "DARK", 1_700_000_000_000L),
            AppSetting("dailyWordGoal", "42", 1_700_000_000_001L),
        )
        db.appSettingDao().upsertAll(settingsBefore)
        assertEquals(settingsBefore, db.appSettingDao().observeAll().first())

        for (table in UserDataTables.ALL) {
            insertOneRow(table)
        }
        for (table in UserDataTables.ALL) {
            assertEquals("种子数据没插进去，后面的「清空」断言就没有意义：$table", 1, count(table))
        }

        // 与 SettingsViewModel.clearBusinessData 调用的是同一个入口（事务、同一份 ALL）
        UserDataTables.clearAll(db)

        for (table in UserDataTables.ALL) {
            assertEquals("清除学习数据后 $table 仍留有行", 0, count(table))
        }
        assertEquals(
            "清除学习数据把 app_settings 也动了：设置必须原样保留",
            settingsBefore,
            db.appSettingDao().observeAll().first(),
        )
    }

    // ── Room 实际 schema ──────────────────────────────────────────

    private fun roomTables(): Set<String> {
        val names = linkedSetOf<String>()
        db.openHelper.readableDatabase.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { cursor ->
            while (cursor.moveToNext()) names += cursor.getString(0)
        }
        return names
    }

    private fun count(table: String): Int {
        db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM `$table`").use { cursor ->
            assertTrue("COUNT 查询没有结果行：$table", cursor.moveToFirst())
            return cursor.getInt(0)
        }
    }

    // ── 按 schema 现算一条最小合法 INSERT ─────────────────────────

    private fun insertOneRow(table: String) {
        val writable = db.openHelper.writableDatabase
        val foreignKeyColumns = foreignKeyColumnsOf(writable, table)
        val columns = ArrayList<Pair<String, String>>()
        query(writable, "PRAGMA table_info(`$table`)") { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(1)
                val type = cursor.getString(2).uppercase()
                val notNull = cursor.getInt(3) != 0
                val hasDefault = !cursor.isNull(4)
                val isPrimaryKey = cursor.getInt(5) != 0
                if (isPrimaryKey && type == "INTEGER") continue // AUTOINCREMENT：交给 SQLite
                if (name in foreignKeyColumns) {
                    // 父表按 UserDataTables.ALL 的顺序先插，自增 id 必为 1
                    columns += name to "1"
                } else if (!notNull) {
                    // 可空列一律 NULL：这些断言只关心「有没有行」，不伪造业务值
                } else if (hasDefault) {
                    // 有 DEFAULT 的 NOT NULL 列交给默认值
                } else {
                    columns += name to literalFor(type)
                }
            }
        }
        val sql = if (columns.isEmpty()) {
            "INSERT INTO `$table` DEFAULT VALUES"
        } else {
            "INSERT INTO `$table` (" + columns.joinToString(", ") { it.first } + ") VALUES (" +
                columns.joinToString(", ") { it.second } + ")"
        }
        try {
            writable.execSQL(sql)
        } catch (error: Exception) {
            throw AssertionError("给 $table 插种子行失败：$sql", error)
        }
    }

    private fun literalFor(type: String): String = when {
        type.contains("INT") -> "1"
        type.contains("REAL") || type.contains("FLOA") || type.contains("DOUB") -> "1.0"
        type.contains("BLOB") -> "x'00'"
        else -> "'x'"
    }

    private fun foreignKeyColumnsOf(writable: SupportSQLiteDatabase, table: String): Set<String> {
        val columns = linkedSetOf<String>()
        query(writable, "PRAGMA foreign_key_list(`$table`)") { cursor ->
            while (cursor.moveToNext()) columns += cursor.getString(3) // "from" 列
        }
        return columns
    }

    private fun query(writable: SupportSQLiteDatabase, sql: String, body: (android.database.Cursor) -> Unit) {
        writable.query(sql).use(body)
    }

    private companion object {
        /** Room / SQLite 自己的记账表，不是用户数据 */
        val INTERNAL_TABLES = setOf("android_metadata", "room_master_table", "sqlite_sequence")
    }
}
