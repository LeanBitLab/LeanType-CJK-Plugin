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
}
