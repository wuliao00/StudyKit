package com.studykit.util.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [BackupArchive.replaceDatabaseSafely] 的换库/回滚行为（Robolectric，无需真机）。
 *
 * 这里故意**不需要**真的造一份 Room 数据库：函数把"最终文件校验"作为参数
 * （`verify: (File) -> Unit`），于是可以用一句 `throw BackupException` 精确模拟
 * "库已换上、但开库校验失败"这个最难复现、也最伤人的时刻，然后断言旧库被原样放回。
 * 真实的 PRAGMA 校验由 [BackupDatabaseValidatorTest] 覆盖，两者拼起来就是完整的恢复链。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupCommitRollbackTest {

    private lateinit var context: Context
    private lateinit var target: File
    private lateinit var staged: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        target = context.getDatabasePath(DB_FILE_NAME)
        target.parentFile?.mkdirs()
        cleanDatabaseDir()
        staged = File(context.cacheDir, "staged-${System.nanoTime()}.db")
        staged.writeText("NEW-DB")
    }

    @After
    fun tearDown() {
        staged.delete()
        cleanDatabaseDir()
    }

    @Test
    fun `成功换库_旧库与伴生文件清掉_最终文件被校验`() {
        writeOldDatabase(main = "OLD-DB", wal = "OLD-WAL")
        var verified: String? = null

        BackupArchive.replaceDatabaseSafely(context, staged) { finalDb ->
            verified = finalDb.readText()
        }

        assertEquals("恢复后数据库内容必须是新库", "NEW-DB", target.readText())
        assertEquals("校验针对的是换好之后的最终文件", "NEW-DB", verified)
        assertFalse("旧库的 WAL 必须删掉，否则旧事务会灌进新库", file("-wal").exists())
        assertFalse("成功之后不应留下回滚副本", rollback().exists())
        assertFalse("成功之后不应留下回滚副本的伴生文件", rollbackFile("-wal").exists())
        assertFalse("moveInto 的兜底临时文件不应残留", File(target.parentFile, "${target.name}.pending").exists())
    }

    @Test
    fun `最终校验失败_旧库与WAL一起放回_不留下新库`() {
        writeOldDatabase(main = "OLD-DB", wal = "OLD-WAL", shm = "OLD-SHM")

        val error = assertThrows(BackupException::class.java) {
            BackupArchive.replaceDatabaseSafely(context, staged) {
                throw BackupException("模拟换库后最终校验失败")
            }
        }

        assertTrue("失败原因要写明已回滚：${error.message}", error.message.orEmpty().contains("已回滚"))
        assertEquals("主库必须恢复到换库前", "OLD-DB", target.readText())
        assertEquals("旧 WAL 必须一起恢复", "OLD-WAL", file("-wal").readText())
        assertEquals("旧 SHM 必须一起恢复", "OLD-SHM", file("-shm").readText())
        assertFalse("回滚完成后回滚副本应清掉", rollback().exists())
        assertFalse("回滚完成后回滚 WAL 应清掉", rollbackFile("-wal").exists())
    }

    @Test
    fun `新库文件缺失导致换名失败_同样回滚旧库`() {
        writeOldDatabase(main = "OLD-DB")
        staged.delete()

        val error = assertThrows(BackupException::class.java) {
            BackupArchive.replaceDatabaseSafely(context, staged) { /* 不应走到这里 */ }
        }

        assertTrue("失败原因要写明已回滚：${error.message}", error.message.orEmpty().contains("已回滚"))
        assertEquals("搬新库失败不能毁掉旧库", "OLD-DB", target.readText())
        assertFalse(rollback().exists())
    }

    @Test
    fun `本机原本没有数据库_校验失败时清掉换上的新库`() {
        assertFalse("前置条件：本机没有库", target.exists())

        val error = assertThrows(BackupException::class.java) {
            BackupArchive.replaceDatabaseSafely(context, staged) {
                throw BackupException("模拟换库后最终校验失败")
            }
        }

        assertTrue(
            "没有旧库可回滚时要说清已清掉新库：${error.message}",
            error.message.orEmpty().contains("原本没有可回滚的数据库"),
        )
        assertFalse("不合格的新库不能留给下一次冷启动", target.exists())
        assertFalse(file("-wal").exists())
        assertFalse(file("-shm").exists())
    }

    @Test
    fun `进程在旧库搬走后新库落位前被杀_冷启动恢复旧库与WAL`() {
        writeOldDatabase(main = "OLD-DB", wal = "OLD-WAL", shm = "OLD-SHM")
        // 精确模拟上一次进程的旧状态，不调用会立即回滚的 replaceDatabaseSafely。
        for (suffix in listOf("-wal", "-shm")) {
            file(suffix).renameTo(rollbackFile(suffix))
        }
        target.renameTo(rollback())
        staged.renameTo(File(target.parentFile, "${target.name}.pending"))

        BackupArchive.recoverInterruptedRestore(context)

        assertEquals("回滚副本不能在未验收新库时被删除", "OLD-DB", target.readText())
        assertEquals("OLD-WAL", file("-wal").readText())
        assertEquals("OLD-SHM", file("-shm").readText())
        assertFalse("回滚后清掉副本", rollback().exists())
        assertFalse("半成品 pending 不得换入主库", File(target.parentFile, "${target.name}.pending").exists())
    }

    @Test
    fun `新库已验收后进程被杀_冷启动保留新库再清副本`() {
        writeOldDatabase(main = "OLD-DB", wal = "OLD-WAL")
        for (suffix in listOf("-wal")) file(suffix).renameTo(rollbackFile(suffix))
        target.renameTo(rollback())
        staged.renameTo(target)
        File(target.parentFile, "${target.name}.restore-committed").writeText("validated\n")

        BackupArchive.recoverInterruptedRestore(context)

        assertEquals("已验收的库是赢家", "NEW-DB", target.readText())
        assertFalse("成功收尾后删除旧库", rollback().exists())
        assertFalse("成功收尾后删除事务标记", File(target.parentFile, "${target.name}.restore-committed").exists())
    }

    @Test
    fun `只有pending半成品且旧库仍在_冷启动不碰旧库`() {
        writeOldDatabase(main = "OLD-DB", wal = "OLD-WAL")
        staged.renameTo(File(target.parentFile, "${target.name}.pending"))

        BackupArchive.recoverInterruptedRestore(context)

        assertEquals("OLD-DB", target.readText())
        assertEquals("OLD-WAL", file("-wal").readText())
        assertFalse(File(target.parentFile, "${target.name}.pending").exists())
    }

    // ── 夹具 ─────────────────────────────────────────────────────

    private fun writeOldDatabase(main: String, wal: String? = null, shm: String? = null) {
        target.writeText(main)
        wal?.let { file("-wal").writeText(it) }
        shm?.let { file("-shm").writeText(it) }
    }

    private fun file(suffix: String): File = File("${target.absolutePath}$suffix")

    private fun rollback(): File = File(target.parentFile, "${target.name}.restore-rollback")

    private fun rollbackFile(suffix: String): File = File("${rollback().absolutePath}$suffix")

    private fun cleanDatabaseDir() {
        target.delete()
        for (suffix in listOf("-wal", "-shm", "-journal")) file(suffix).delete()
        rollback().delete()
        for (suffix in listOf("-wal", "-shm", "-journal")) rollbackFile(suffix).delete()
        File(target.parentFile, "${target.name}.pending").delete()
        File(target.parentFile, "${target.name}.restore-committed").delete()
    }
}
