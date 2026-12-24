// SPDX-License-Identifier: GPL-3.0-only
package com.leanbitlab.leantype.cjk.plugin

import android.content.Context
import android.icu.text.Transliterator
import android.os.Build
import android.util.Log
import com.leanbitlab.leantype.cjk.plugin.japanese.JapaneseDictionary
import com.leanbitlab.leantype.cjk.plugin.japanese.JapaneseEngine
import helium314.keyboard.latin.cjk.CjkCandidate
import helium314.keyboard.latin.cjk.CjkContextData
import helium314.keyboard.latin.cjk.ICjkEngine
import java.io.File
import java.io.FileOutputStream

class CjkEngineImpl : ICjkEngine {

    private var activeLanguage = "zh"
    private var useTraditional = false
    // shortcut: character conversion without regional vocabulary, needs Android 10; use OpenCC if users report wrong words
    private val toTraditional: Transliterator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Transliterator.getInstance("Simplified-Traditional") else null
    }
    private var isPinyinReady = false
    private var isJapaneseReady = false

    // Chinese Pinyin Engine state
    private val pinyinBuffer = StringBuilder()
    private var pinyinCursor = 0
    private var lastPinyinCandidateCount = 0
    private var pendingPinyinCommit: String? = null
    private var cachedPinyinContext: CjkContextData? = null

    // Japanese Engine
    private var japaneseDictionary: JapaneseDictionary? = null
    private var japaneseEngine: JapaneseEngine? = null

    override fun getInterfaceVersion(): Int = 2

    override fun setLocale(locale: String): Boolean {
        val lang = locale.lowercase().split("_", "-")[0]
        if (lang == "ja" || lang == "zh") {
            if (activeLanguage != lang) {
                clearComposition()
                activeLanguage = lang
                Log.d(TAG, "Switched CJK engine active language to $activeLanguage")
            }
            useTraditional = isTraditionalChinese(locale)
            return true
        }
        return false
    }

    // the Pinyin dictionary is Simplified, so only the output is converted; the decoder keeps working by index
    private fun localized(text: String): String =
        if (useTraditional) toTraditional?.transliterate(text) ?: text else text

    override fun supportsLanguage(language: String): Boolean {
        val lang = language.lowercase().split("_", "-")[0]
        return lang == "zh" || lang == "ja"
    }

    override fun init(context: Context, sharedDir: String, userDir: String): Boolean {
        try {
            val sharedFolder = File(sharedDir).apply { mkdirs() }
            val userFolder = File(userDir).apply { mkdirs() }

            // 1. Initialize Chinese Pinyin Engine
            if (PinyinDecoderJni.isNativeLoaded()) {
                val pinyinDictFile = File(sharedFolder, DICT_PINYIN_FILENAME)
                if (extractAsset(context, DICT_PINYIN_FILENAME, pinyinDictFile)) {
                    val userDictFile = File(userFolder, USER_PINYIN_FILENAME)
                    val success = PinyinDecoderJni.nativeOpenDecoder(
                        pinyinDictFile.absolutePath,
                        userDictFile.absolutePath
                    )
                    if (success) {
                        isPinyinReady = true
                        Log.i(TAG, "Pinyin decoder engine initialized successfully")
                    } else {
                        Log.e(TAG, "Failed to open Pinyin decoder: ${pinyinDictFile.absolutePath}")
                    }
                }
            } else {
                Log.w(TAG, "Native library jni_pinyin is not loaded")
            }

            // 2. Initialize Japanese Engine
            val jaDictFile = File(sharedFolder, DICT_JAPANESE_FILENAME)
            if (extractAsset(context, DICT_JAPANESE_FILENAME, jaDictFile)) {
                val jaUserDictFile = File(userFolder, USER_JAPANESE_FILENAME)
                val jaDict = JapaneseDictionary()
                if (jaDict.init(jaDictFile, jaUserDictFile)) {
                    japaneseDictionary = jaDict
                    japaneseEngine = JapaneseEngine(jaDict)
                    isJapaneseReady = true
                    Log.i(TAG, "Japanese engine initialized successfully")
                } else {
                    Log.e(TAG, "Failed to initialize Japanese dictionary: ${jaDictFile.absolutePath}")
                }
            }

            return isPinyinReady || isJapaneseReady
        } catch (e: Exception) {
            Log.e(TAG, "Exception during CJK engine initialization", e)
            return false
        }
    }

    override fun isAvailable(): Boolean {
        return if (activeLanguage == "ja") isJapaneseReady else isPinyinReady
    }

    override fun processKey(keysym: Int, mask: Int): Boolean {
        if (!isAvailable()) return false

        if (activeLanguage == "ja") {
            return japaneseEngine?.processKey(keysym, mask) ?: false
        }

        // Chinese Pinyin processing
        when (keysym) {
            XK_LEFT -> {
                if (pinyinBuffer.isNotEmpty()) {
                    if (pinyinCursor > 0) {
                        pinyinCursor--
                        updatePinyinContext(lastPinyinCandidateCount)
                    }
                    return true
                }
                return false
            }

            XK_RIGHT -> {
                if (pinyinBuffer.isNotEmpty()) {
                    if (pinyinCursor < pinyinBuffer.length) {
                        pinyinCursor++
                        updatePinyinContext(lastPinyinCandidateCount)
                    }
                    return true
                }
                return false
            }

            XK_BACKSPACE -> {
                if (pinyinBuffer.isNotEmpty()) {
                    if (pinyinCursor > 0) {
                        pinyinBuffer.deleteCharAt(pinyinCursor - 1)
                        pinyinCursor--
                        if (pinyinBuffer.isEmpty()) {
                            clearComposition()
                        } else {
                            val count = searchCurrentPinyin()
                            updatePinyinContext(count)
                        }
                    }
                    // at the start there is nothing to delete here, and the text before it is not ours
                    return true
                }
                return false
            }

            XK_DELETE -> {
                if (pinyinBuffer.isNotEmpty()) {
                    if (pinyinCursor < pinyinBuffer.length) {
                        pinyinBuffer.deleteCharAt(pinyinCursor)
                        if (pinyinBuffer.isEmpty()) {
                            clearComposition()
                        } else {
                            val count = searchCurrentPinyin()
                            updatePinyinContext(count)
                        }
                        return true
                    }
                    return false
                }
                return false
            }

            XK_RETURN -> {
                if (pinyinBuffer.isNotEmpty()) {
                    pendingPinyinCommit = composedText()
                    clearComposition()
                    return true
                }
                return false
            }

            XK_SPACE -> {
                if (pinyinBuffer.isNotEmpty()) {
                    val candidates = cachedPinyinContext?.candidates
                    if (!candidates.isNullOrEmpty()) {
                        return selectCandidate(0)
                    } else {
                        pendingPinyinCommit = composedText()
                        clearComposition()
                        return true
                    }
                }
                return false
            }

            // Quick selection with numeric keys 1..9
            in '1'.code..'9'.code -> {
                if (pinyinBuffer.isNotEmpty()) {
                    val index = keysym - '1'.code
                    return selectCandidate(index)
                }
                return false
            }

            // Letters 'a'..'z', 'A'..'Z', or single quote '\'' delimiter
            in 'a'.code..'z'.code, in 'A'.code..'Z'.code, '\''.code -> {
                // the decoder only searches this many characters: more would be committed without its tail
                if (pinyinBuffer.length >= MAX_PINYIN_LENGTH) return true
                val ch = keysym.toChar()
                pinyinBuffer.insert(pinyinCursor, ch)
                pinyinCursor++
                val count = searchCurrentPinyin()
                updatePinyinContext(count)
                return true
            }

            // Punctuation handling during active composition: commit candidate 0 + Chinese punctuation
            ','.code, '.'.code, '!'.code, '?'.code, ':'.code, ';'.code,
            0xff0c /* ， */, 0x3002 /* 。 */, 0xff01 /* ！ */, 0xff1f /* ？ */,
            0xff1a /* ： */, 0xff1b /* ； */, 0x3001 /* 、 */ -> {
                if (pinyinBuffer.isNotEmpty()) {
                    val topCandidate = cachedPinyinContext?.candidates?.firstOrNull()?.text ?: composedText()
                    val tail = if (topCandidate == composedText()) "" else undecodedTail()
                    val punctChar = when (keysym) {
                        ','.code, 0xff0c -> "，"
                        '.'.code, 0x3002 -> "。"
                        '!'.code, 0xff01 -> "！"
                        '?'.code, 0xff1f -> "？"
                        ':'.code, 0xff1a -> "："
                        ';'.code, 0xff1b -> "；"
                        0x3001 -> "、"
                        else -> keysym.toChar().toString()
                    }
                    pendingPinyinCommit = topCandidate + tail + punctChar
                    clearComposition()
                    return true
                }
                return false
            }
        }

        return false
    }

    override fun getContext(): CjkContextData? {
        return if (activeLanguage == "ja") {
            japaneseEngine?.getContext()
        } else {
            cachedPinyinContext?.let { context ->
                context.copy(preedit = localized(context.preedit), candidates = context.candidates.map { it.copy(text = localized(it.text)) })
            }
        }
    }

    override fun getCommit(): String? {
        return if (activeLanguage == "ja") {
            japaneseEngine?.getCommit()
        } else {
            val commit = pendingPinyinCommit
            pendingPinyinCommit = null
            commit?.let { localized(it) }
        }
    }

    override fun selectCandidate(index: Int): Boolean {
        if (!isAvailable()) return false

        if (activeLanguage == "ja") {
            return japaneseEngine?.selectCandidate(index) ?: false
        }

        // Chinese Pinyin candidate selection
        if (pinyinBuffer.isEmpty()) return false
        val candidates = cachedPinyinContext?.candidates ?: return false
        if (index !in candidates.indices) return false

        val chosenText = candidates[index].text
        if (chosenText == composedText()) {
            pendingPinyinCommit = chosenText
            clearComposition()
            return true
        }
        val tail = undecodedTail()
        val newCandCount = PinyinDecoderJni.nativeChoose(index)
        val fixedLen = PinyinDecoderJni.nativeGetFixedLen()
        val pyStr = PinyinDecoderJni.nativeGetPyStr(false)

        if (newCandCount <= 1 || fixedLen >= pyStr.length || newCandCount == 0) {
            val fullText = if (newCandCount == 1) {
                PinyinDecoderJni.nativeGetCandidate(0) ?: chosenText
            } else {
                chosenText
            }
            pendingPinyinCommit = fullText + tail
            clearComposition()
            return true
        }

        lastPinyinCandidateCount = newCandCount
        updatePinyinContext(newCandCount)
        return true
    }

    override fun clearComposition() {
        if (activeLanguage == "ja") {
            japaneseEngine?.clearComposition()
        } else {
            pinyinBuffer.clear()
            pinyinCursor = 0
            lastPinyinCandidateCount = 0
            cachedPinyinContext = null
            if (isPinyinReady) {
                PinyinDecoderJni.nativeResetSearch()
            }
        }
    }

    override fun destroySession() {
        clearComposition()
        if (isPinyinReady) {
            PinyinDecoderJni.nativeFlushCache()
        }
        japaneseDictionary?.flush()
    }

    override fun cleanup() {
        clearComposition()
        if (isPinyinReady) {
            PinyinDecoderJni.nativeCloseDecoder()
            isPinyinReady = false
        }
        japaneseDictionary?.close()
        japaneseDictionary = null
        japaneseEngine = null
        isJapaneseReady = false
    }

    private fun extractAsset(context: Context, filename: String, destinationFile: File): Boolean {
        if (destinationFile.exists() && destinationFile.length() > 0L) {
            return true
        }

        Log.i(TAG, "Extracting $filename to ${destinationFile.absolutePath}")
        val inputStream = javaClass.classLoader?.getResourceAsStream("assets/$filename")
            ?: try {
                context.createPackageContext("com.leanbitlab.leantype.cjk.plugin", 0).assets.open(filename)
            } catch (_: Exception) {
                null
            }
            ?: try {
                context.assets.open(filename)
            } catch (_: Exception) {
                null
            }

        if (inputStream != null) {
            inputStream.use { input ->
                FileOutputStream(destinationFile).use { output ->
                    input.copyTo(output)
                }
            }
            return true
        } else {
            Log.e(TAG, "Could not locate $filename in plugin bundle")
            return false
        }
    }

    private fun searchCurrentPinyin(): Int {
        if (pinyinBuffer.isEmpty()) {
            lastPinyinCandidateCount = 0
            return 0
        }
        val query = normalizePinyin(pinyinBuffer.toString().lowercase())
        val count = PinyinDecoderJni.nativeSearch(query)
        lastPinyinCandidateCount = count
        return count
    }

    /** What is shown and what Enter commits: the picked characters, then the letters not picked yet. */
    private fun composedText(): String {
        val raw = pinyinBuffer.toString()
        val picked = PinyinDecoderJni.nativeGetFixedLen()
        if (picked == 0) return raw
        val sentence = PinyinDecoderJni.nativeGetCandidate(0) ?: return raw
        return sentence.take(picked) + raw.substring(rawIndex(raw, PinyinDecoderJni.nativeGetFixedLetters())).trimStart('\'')
    }

    /** The letters at the end that the decoder can't read, no candidate contains them. */
    private fun undecodedTail(): String {
        val raw = pinyinBuffer.toString()
        return raw.substring(rawIndex(raw, PinyinDecoderJni.nativeGetPyStr(true).length)).trim('\'')
    }

    private fun updatePinyinContext(candidateCount: Int) {
        if (pinyinBuffer.isEmpty()) {
            cachedPinyinContext = null
            return
        }

        val raw = pinyinBuffer.toString()
        val composed = composedText()
        val pyStr = PinyinDecoderJni.nativeGetPyStr(false)
        val base = if (composed != raw) composed else if (pyStr.isNotEmpty() && pyStr.replace("'", "").length == raw.length) {
            applyCasing(pyStr, raw)
        } else {
            raw
        }
        // left of the letters the cursor has no place between the picked characters, it stays behind them
        val cursor = if (composed == raw) pinyinCursor
            else (base.length - (raw.length - pinyinCursor)).coerceAtLeast(PinyinDecoderJni.nativeGetFixedLen())
        val preeditDisplay = if (cursor in 0 until base.length) {
            StringBuilder(base).insert(cursor, '|').toString()
        } else {
            base
        }

        val maxFetch = if (candidateCount > 0) minOf(candidateCount, MAX_CANDIDATES_PER_PAGE) else 0
        val candidateList = ArrayList<CjkCandidate>(maxFetch + 1)

        for (i in 0 until maxFetch) {
            val candText = PinyinDecoderJni.nativeGetCandidate(i)
            if (!candText.isNullOrEmpty()) {
                candidateList.add(CjkCandidate(index = i, text = candText, comment = null))
            }
        }

        // If no Chinese candidates were found or raw buffer has uppercase letters, include raw text as fallback candidate
        if (candidateList.isEmpty() || raw.any { it.isUpperCase() }) {
            if (candidateList.none { it.text == composed }) {
                candidateList.add(CjkCandidate(index = candidateList.size, text = composed, comment = null))
            }
        }

        cachedPinyinContext = CjkContextData(
            preedit = preeditDisplay,
            candidates = candidateList,
            selectedIndex = 0,
            hasPrevPage = false,
            hasNextPage = candidateCount > MAX_CANDIDATES_PER_PAGE
        )
    }

    private fun applyCasing(segmented: String, rawWithCase: String): String {
        val sb = StringBuilder(segmented.length)
        var rawIdx = 0
        for (i in segmented.indices) {
            val c = segmented[i]
            if (c == '\'') {
                sb.append(c)
            } else if (rawIdx < rawWithCase.length) {
                val orig = rawWithCase[rawIdx]
                sb.append(if (orig.isUpperCase()) c.uppercaseChar() else c.lowercaseChar())
                rawIdx++
            } else {
                sb.append(c)
            }
        }
        return sb.toString()
    }

    companion object {
        internal fun normalizePinyin(raw: String): String {
            if (raw.isEmpty()) return raw
            // 1. Map [ln]ve -> [ln]ue (e.g. lve -> lue, nve -> nue, lvexian -> luexian)
            var s = REGEX_L_N_VE.replace(raw, "$1ue")
            // 2. Map [jqxy]v -> [jqxy]u (e.g. jv -> ju, qv -> qu, xv -> xu, yv -> yu, xve -> xue)
            s = REGEX_J_Q_X_Y_V.replace(s, "$1u")
            // 3. Map isolated v at start of word or after syllable delimiter ' (e.g. v -> yu, ve -> yue, van -> yuan, vn -> yun)
            s = REGEX_ISOLATED_V.replace(s, "$1yu")
            return s
        }

        /** Index in [raw] for a length in the normalized string, where a lone v is one letter longer (yu). */
        internal fun rawIndex(raw: String, normalizedLength: Int): Int =
            raw.indices.firstOrNull { normalizePinyin(raw.substring(0, it).lowercase()).length >= normalizedLength } ?: raw.length

        internal fun isTraditionalChinese(locale: String): Boolean {
            val parts = locale.split("_", "-")
            if (!parts[0].equals("zh", ignoreCase = true) || parts.any { it.equals("Hans", ignoreCase = true) }) return false
            return parts.drop(1).any { it.uppercase() in setOf("HANT", "TW", "HK", "MO") }
        }

        private const val TAG = "CjkEngineImpl"
        private const val DICT_PINYIN_FILENAME = "dict_pinyin.dat"
        private const val USER_PINYIN_FILENAME = "usr_pinyin.dat"
        private const val DICT_JAPANESE_FILENAME = "dict_japanese.dat"
        private const val USER_JAPANESE_FILENAME = "usr_japanese.dat"
        private const val MAX_CANDIDATES_PER_PAGE = 30
        // kMaxSearchSteps (40) in dictdef.h, minus the end mark
        private const val MAX_PINYIN_LENGTH = 39

        private const val XK_BACKSPACE = 0xff08
        private const val XK_RETURN = 0xff0d
        private const val XK_SPACE = 0x0020
        private const val XK_DELETE = 0xffff
        private const val XK_LEFT = 0xff51
        private const val XK_RIGHT = 0xff53

        private val REGEX_L_N_VE = Regex("([lnLN])ve")
        private val REGEX_J_Q_X_Y_V = Regex("([jqxyJQXY])v")
        private val REGEX_ISOLATED_V = Regex("(^|')v")
    }
}
