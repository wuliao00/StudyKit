package com.studykit.util.backup

import android.database.sqlite.SQLiteDatabase
import com.studykit.data.AppDatabase
import java.io.File

/**
 * 在**碰真数据之前**给解包出来的 `studykit.db` 做体检。
 *
 * ## 为什么非做不可
 *
 * 恢复是唯一会覆盖用户全部学习数据的动作，而旧流程只验了「字节数与 CRC 和 manifest 相符」：
 * 一个被手工改过、或从更高版本应用导出的库，CRC 完全可能自洽，换上去之后 Room 才在开库时抛
 * `Migration not found` / `SQLITE_CORRUPT` —— 那时旧库已经被换掉，用户连"恢复失败、数据还在"
 * 都没有。三道 PRAGMA 都是只读查询，先把"换上去也打不开"的包挡在门外：
 *
 * 1. `PRAGMA user_version`：Room schema 版本。高于本应用支持值 → 拒绝（Room 没有向下迁移）；
 *    为 0 或负数 → 拒绝（不是 Room 建出来的库，没法保证表结构）。
 *    低于当前版本是**允许**的：本应用保留着 1→16 的迁移链，恢复老备份后首次开库会正常升级。
 * 2. `PRAGMA integrity_check`：必须是单独一行 `ok`。哪怕还能读出 user_version，解不开的页
 *    也会在恢复后炸在某个用户点开的页面上。
 * 3. `PRAGMA foreign_key_check`：必须没有行。悬空子表在正常写入时会被外键拦住，能留下的
 *    只可能是包被改过 / 导出方绕过外键写的；恢复进来等于把一份不自洽的数据当好的。
 *
 * ## 为什么用读写的打开方式
 *
 * 导出端做完 `wal_checkpoint(TRUNCATE)` 后主库仍是 WAL 模式，只读打开且没有 `-shm` 时
 * SQLite 可能直接报 "unable to open database file"。这里打开的是 cacheDir 里的一次性副本
 * （以及换库后目标文件本身），没有"别改它"的义务；只发 PRAGMA、不写业务数据。
 *
 * 失败一律 [BackupException]，message 带根因与"未改动任何数据"的承诺（调用点保证在 commit 之前）。
 */
internal object BackupDatabaseValidator {

    /** Room 迁移链的起点：v1 之后才有本应用认识的表结构 */
    const val MIN_SUPPORTED_SCHEMA_VERSION = 1

    /**
     * @param dbFile 解包到暂存目录的数据库文件
     * @param expectedSchemaVersion manifest 自述的 schema 版本；0 = 老包没带，不比对
     * @throws BackupException 文件缺失/不是 SQLite/版本过高/完整性或外键检查不通过
     */
    fun validate(dbFile: File, expectedSchemaVersion: Int) {
        if (!dbFile.isFile || dbFile.length() <= 0L) {
            throw BackupException(
                "备份里的数据库文件不存在或为空（${dbFile.absolutePath}）：包被截断，已中止，未改动任何数据",
            )
        }
        val db = try {
            // 不用 OPEN_READONLY：WAL 模式且无 -shm 时只读打开会失败，而这里面对的是暂存副本。
            SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READWRITE)
        } catch (error: Exception) {
            throw BackupException(
                "备份里的数据库打不开（不是 SQLite 文件或文件已损坏）：${error.rootCauseText()}，已中止，未改动任何数据",
                error,
            )
        }
        try {
            val schemaVersion = readIntPragma(db, "PRAGMA user_version")
            if (schemaVersion < MIN_SUPPORTED_SCHEMA_VERSION) {
                throw BackupException(
                    "备份数据库没有有效的 schema 版本（PRAGMA user_version=$schemaVersion）：" +
                        "这不是本应用 Room 建出来的库，已中止，未改动任何数据",
                )
            }
            if (schemaVersion > AppDatabase.SCHEMA_VERSION) {
                throw BackupException(
                    "备份数据库 schema 版本 v$schemaVersion 高于本应用支持的 " +
                        "v${AppDatabase.SCHEMA_VERSION}（这个包来自更新版本的 StudyKit），" +
                        "本应用打不开它，已中止，未改动任何数据",
                )
            }
            if (expectedSchemaVersion > 0 && schemaVersion != expectedSchemaVersion) {
                throw BackupException(
                    "manifest 记的数据库 schema 版本 v$expectedSchemaVersion 与库文件实际的 " +
                        "v$schemaVersion 不一致：包被改过或打包错位，已中止，未改动任何数据",
                )
            }
            val integrity = firstColumn(db, "PRAGMA integrity_check")
            if (integrity.size != 1 || !integrity[0].equals("ok", ignoreCase = true)) {
                val detail = integrity.take(3).joinToString("；").ifEmpty { "没有任何结果行" }
                throw BackupException(
                    "备份数据库完整性检查不通过（integrity_check：$detail）：" +
                        "包损坏或被改过，已中止，未改动任何数据",
                )
            }
            val foreignKeyViolations = firstColumn(db, "PRAGMA foreign_key_check")
            if (foreignKeyViolations.isNotEmpty()) {
                throw BackupException(
                    "备份数据库外键检查发现 ${foreignKeyViolations.size} 处悬空引用" +
                        "（例如 ${foreignKeyViolations.first()}）：包里的表不自洽，已中止，未改动任何数据",
                )
            }
        } catch (error: BackupException) {
            throw error
        } catch (error: Exception) {
            throw BackupException(
                "校验备份数据库失败：${error.rootCauseText()}，已中止，未改动任何数据",
                error,
            )
        } finally {
            db.close()
        }
    }

    private fun readIntPragma(db: SQLiteDatabase, sql: String): Int {
        db.rawQuery(sql, null).use { cursor ->
            if (!cursor.moveToFirst()) {
                throw BackupException("PRAGMA 没有返回结果行：$sql")
            }
            return cursor.getInt(0)
        }
    }

    private fun firstColumn(db: SQLiteDatabase, sql: String): List<String> {
        val rows = ArrayList<String>()
        db.rawQuery(sql, null).use { cursor ->
            while (cursor.moveToNext()) {
                rows += cursor.getString(0) ?: ""
            }
        }
        return rows
    }
}
