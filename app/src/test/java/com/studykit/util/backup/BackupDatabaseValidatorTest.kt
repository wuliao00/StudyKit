package com.studykit.util.backup

import android.database.sqlite.SQLiteDatabase
import com.studykit.data.AppDatabase
import java.io.File
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [BackupDatabaseValidator] 的单测：恢复前那三道 PRAGMA 闸门。
 *
 * 走 Robolectric 真 SQLite，而不是 mock：要验的正是"真实 SQLite 对一份真实文件怎么回答"，
 * mock 掉之后 `integrity_check` / `foreign_key_check` 的返回形状（单行 ok / 多行错误、空结果）
 * 就全靠我猜，测试也就失去意义。不需要设备、也不需要 ContentResolver，CI 的
 * `testDebugUnitTest` 就能跑。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupDatabaseValidatorTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `当前 schema 版本的完好库通过校验`() {
        val db = createDatabase(AppDatabase.SCHEMA_VERSION)
        BackupDatabaseValidator.validate(db, AppDatabase.SCHEMA_VERSION)
        // 老包 manifest 不带 schema 版本（0）时同样通过：以库文件自己的 user_version 为准
        BackupDatabaseValidator.validate(db, 0)
    }

    @Test
    fun `旧 schema 版本的库允许恢复并由迁移链升级`() {
        BackupDatabaseValidator.validate(createDatabase(AppDatabase.SCHEMA_VERSION - 1), 0)
        BackupDatabaseValidator.validate(createDatabase(AppDatabase.SCHEMA_VERSION - 1), AppDatabase.SCHEMA_VERSION - 1)
    }

    @Test
    fun `更高 schema 版本被拒绝且说明未改动数据`() {
        val db = createDatabase(AppDatabase.SCHEMA_VERSION + 1)
        val error = assertThrows(BackupException::class.java) {
            BackupDatabaseValidator.validate(db, 0)
        }
        val message = error.message.orEmpty()
        assertTrue("要说清是哪一版高于哪一版：$message", message.contains("${AppDatabase.SCHEMA_VERSION + 1}"))
        assertTrue("要告诉用户未改动任何数据：$message", message.contains("未改动任何数据"))
    }

    @Test
    fun `user_version 为 0 的库被拒绝`() {
        val db = createDatabase(0)
        val error = assertThrows(BackupException::class.java) {
            BackupDatabaseValidator.validate(db, 0)
        }
        assertTrue(
            "不是本应用 Room 建出来的库不能放行：${error.message}",
            error.message.orEmpty().contains("schema 版本"),
        )
    }

    @Test
    fun `损坏的数据库文件被拒绝`() {
        val db = File(tmp.newFolder(), "studykit.db")
        db.writeBytes(ByteArray(4096) { 0x5A }) // 不是 SQLite 头，任何 PRAGMA 都读不出来
        val error = assertThrows(BackupException::class.java) {
            BackupDatabaseValidator.validate(db, 0)
        }
        assertTrue("要带根因并承诺未改动数据：${error.message}", error.message.orEmpty().contains("未改动任何数据"))
    }

    @Test
    fun `外键检查有悬空行时被拒绝`() {
        val db = createDatabase(AppDatabase.SCHEMA_VERSION, withOrphanChildRow = true)
        val error = assertThrows(BackupException::class.java) {
            BackupDatabaseValidator.validate(db, 0)
        }
        assertTrue(
            "悬空子表必须在换库前拦下：${error.message}",
            error.message.orEmpty().contains("外键"),
        )
    }

    @Test
    fun `manifest 自述 schema 与库文件实际不一致时被拒绝`() {
        val db = createDatabase(AppDatabase.SCHEMA_VERSION - 1)
        val error = assertThrows(BackupException::class.java) {
            BackupDatabaseValidator.validate(db, AppDatabase.SCHEMA_VERSION)
        }
        val message = error.message.orEmpty()
        assertTrue("要指出 manifest 与库文件不一致：$message", message.contains("不一致"))
        assertTrue("要承诺未改动数据：$message", message.contains("未改动任何数据"))
    }

    @Test
    fun `空文件被拒绝而不是被当成零字节的合法库`() {
        val db = File(tmp.newFolder(), "studykit.db").apply { createNewFile() }
        val error = assertThrows(BackupException::class.java) {
            BackupDatabaseValidator.validate(db, 0)
        }
        assertTrue(error.message.orEmpty().contains("不存在或为空"))
    }

    // ── 造库 ─────────────────────────────────────────────────────

    /**
     * 一份最小 Room 形状的库：`PRAGMA user_version` 可控，可选地留一条悬空外键行。
     * `foreign_keys` 在裸 SQLite 连接上默认关闭，所以 orphan 行插得进去 ——
     * 这正是"绕开外键写出来的包"的形状，`foreign_key_check` 不需要外键开启也能查出来。
     */
    private fun createDatabase(version: Int, withOrphanChildRow: Boolean = false): File {
        val file = File(tmp.newFolder(), "studykit.db")
        val db = SQLiteDatabase.openOrCreateDatabase(file, null)
        try {
            db.execSQL("CREATE TABLE words (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, word TEXT NOT NULL)")
            db.execSQL("INSERT INTO words (word) VALUES ('seed')")
            if (withOrphanChildRow) {
                db.execSQL("CREATE TABLE parents (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL)")
                db.execSQL(
                    "CREATE TABLE children (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "parent_id INTEGER NOT NULL, " +
                        "FOREIGN KEY(parent_id) REFERENCES parents(id))",
                )
                db.execSQL("INSERT INTO children (parent_id) VALUES (42)")
            }
            db.execSQL("PRAGMA user_version = $version")
        } finally {
            db.close()
        }
        return file
    }
}
