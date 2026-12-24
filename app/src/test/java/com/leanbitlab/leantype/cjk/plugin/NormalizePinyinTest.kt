// SPDX-License-Identifier: GPL-3.0-only
package com.leanbitlab.leantype.cjk.plugin

import org.junit.Assert.assertEquals
import org.junit.Test

class NormalizePinyinTest {
    @Test
    fun vIsRewrittenToTheSpellingTheDictionaryKnows() {
        val cases = mapOf(
            "lve" to "lue", "nve" to "nue", "lvexian" to "luexian",
            "jv" to "ju", "qv" to "qu", "xve" to "xue", "yv" to "yu",
            "v" to "yu", "van" to "yuan", "ni'van" to "ni'yuan",
            // lü and nü are spelled with v in the dictionary: left alone
            "lv" to "lv", "nv" to "nv", "nihao" to "nihao", "" to "",
        )
        for ((raw, expected) in cases) assertEquals(raw, expected, CjkEngineImpl.normalizePinyin(raw))
    }

    @Test
    fun positionsAreMappedBackToTheTypedLetters() {
        assertEquals(2, CjkEngineImpl.rawIndex("nihao", 2))
        assertEquals(3, CjkEngineImpl.rawIndex("vanhao", 4)) // searched as yuanhao
        assertEquals(5, CjkEngineImpl.rawIndex("zhongvv", 5))
        assertEquals(5, CjkEngineImpl.rawIndex("nihao", 5))
        assertEquals(0, CjkEngineImpl.rawIndex("uu", 0))
    }
}
