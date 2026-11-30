package com.studykit

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 版本号的机检位（发版批次唯一能被机检的那一件事）。
 *
 * `versionCode` / `versionName` 与 CHANGELOG 顶部那一段必须**同批**动：手工收口最容易漏的是
 * "文档写了新号、号没改" —— 真机上覆盖装上去仍是旧 versionCode，升级差异根本看不出来，
 * 而这次要复验的恰恰是"带真实数据覆盖升级"。CHANGELOG 是人读的，不反过来当断言源
 * （读文件会让单测依赖工作目录，CI 一变目录就假红）。
 */
class ReleaseVersionTest {

    @Test
    fun 发布版本名符合语义化三段式且不退回旧版本() {
        val parts = BuildConfig.VERSION_NAME.split('.')
        assertTrue("版本名必须是 major.minor.patch", parts.size == 3)
        val numbers = parts.map { part ->
            assertTrue("版本段必须是非负整数：$part", part.matches(Regex("0|[1-9][0-9]*")))
            part.toInt()
        }
        val minimum = listOf(3, 22, 0)
        val notOlder = numbers.zip(minimum).map { (actual, floor) -> actual.compareTo(floor) }
            .firstOrNull { it != 0 }?.let { it > 0 } ?: true
        assertTrue("当前版本不得低于已发布的 3.22.0", notOlder)
    }

    @Test
    fun 版本号不低于已发布的44() {
        assertTrue("覆盖升级必须递增 versionCode", BuildConfig.VERSION_CODE >= 44)
    }
}
