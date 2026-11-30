package com.studykit

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

/**
 * 系统自动备份策略的源码级守卫（纯 JVM，不依赖 Android 运行时）。
 *
 * 与 `.github/check-system-backup-policy.sh` 同一条规则的两道闸：
 * - 脚本给 CI 在构建前提供快速失败；
 * - 这条单测给本地 `testDebugUnitTest` 提供同样的断言（先改 manifest 的人会在单测里看到红）。
 *
 * 为什么不用 Robolectric 读合并后的 ApplicationInfo：合并 manifest 受变体/工具链影响，
 * 而这里要钉的是**源码里有没有写回旧配置**。纯文本断言更直白，也不会因 SDK 差异变脆。
 */
@RunWith(JUnit4::class)
class BackupPolicyTest {

    @Test
    fun `AndroidManifest 关闭系统自动备份且不再配置备份规则`() {
        val manifest = sourceFile("AndroidManifest.xml").readText()
        assertTrue(
            "必须显式 allowBackup=false（严格本地隐私路线）：\n$manifest",
            manifest.contains("android:allowBackup=\"false\""),
        )
        assertFalse(
            "不得再出现 allowBackup=\"true\"",
            manifest.contains("android:allowBackup=\"true\""),
        )
        assertFalse(
            "allowBackup=false 之后不得再挂 fullBackupContent",
            manifest.contains("android:fullBackupContent="),
        )
        assertFalse(
            "allowBackup=false 之后不得再挂 dataExtractionRules",
            manifest.contains("android:dataExtractionRules="),
        )
    }

    @Test
    fun `res xml 里不再保留任何备份规则文件`() {
        val xmlDir = sourceDir("res/xml")
        val offenders = xmlDir.listFiles().orEmpty()
            .filter { it.isFile && it.extension.equals("xml", ignoreCase = true) }
            .filter { file ->
                val text = file.readText()
                text.contains("<full-backup-content") ||
                    text.contains("<data-extraction-rules") ||
                    (text.contains("<exclude") && text.contains("domain=\"database\""))
            }
            .map { it.name }
        assertTrue(
            "res/xml 里仍有只排除 database 的备份规则（会被误读为系统备份仍存在）：$offenders",
            offenders.isEmpty(),
        )
    }

    /** 单测工作目录可能是模块目录或仓库根目录，两种布局都认 */
    private fun sourceFile(relative: String): File =
        listOf(File("src/main/$relative"), File("app/src/main/$relative"))
            .firstOrNull { it.isFile }
            ?: error("找不到 app/src/main/$relative（单测工作目录=${File(".").absolutePath}）")

    private fun sourceDir(relative: String): File =
        listOf(File("src/main/$relative"), File("app/src/main/$relative"))
            .firstOrNull { it.isDirectory }
            ?: error("找不到 app/src/main/$relative（单测工作目录=${File(".").absolutePath}）")
}
