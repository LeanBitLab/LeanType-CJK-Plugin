// SPDX-License-Identifier: GPL-3.0-only
package com.leanbitlab.leantype.cjk.plugin

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TraditionalLocaleTest {
    @Test
    fun onlyTraditionalChineseLocalesAreConverted() {
        for (locale in listOf("zh-TW", "zh_HK", "zh-MO", "zh-Hant", "zh-Hant-CN"))
            assertTrue(locale, CjkEngineImpl.isTraditionalChinese(locale))
        for (locale in listOf("zh", "zh-CN", "zh_SG", "zh-Hans-HK", "ja-JP", "en-TW"))
            assertFalse(locale, CjkEngineImpl.isTraditionalChinese(locale))
    }
}
