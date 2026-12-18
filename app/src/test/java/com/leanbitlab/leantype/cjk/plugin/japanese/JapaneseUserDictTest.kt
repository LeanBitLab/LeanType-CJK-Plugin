// SPDX-License-Identifier: GPL-3.0-only
package com.leanbitlab.leantype.cjk.plugin.japanese

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class JapaneseUserDictTest {
    @Test
    fun flushReplacesTheFileWithoutLeavingATempFile() {
        val dictFile = listOf("src/main/assets/dict_japanese.dat", "app/src/main/assets/dict_japanese.dat").map(::File).first { it.exists() }
        val dir = createTempDir("usr_ja")
        val userFile = File(dir, "usr.dat")
        userFile.writeText("old\tx\n") // an earlier save that the flush must replace whole
        val dict = JapaneseDictionary()
        assertTrue(dict.init(dictFile, userFile))
        dict.recordWord("あ", "亜")
        dict.flush()
        assertFalse(File(dir, "usr.dat.tmp").exists())
        val again = JapaneseDictionary()
        assertTrue(again.init(dictFile, userFile))
        assertEquals("亜", again.lookup("あ").first())
        dict.close(); again.close(); dir.deleteRecursively()
    }
}
