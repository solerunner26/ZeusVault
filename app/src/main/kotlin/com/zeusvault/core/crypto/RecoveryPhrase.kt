package com.zeusvault.core.crypto

/**
 * 24-word recovery phrase (BIP-39 English list, 256 bits of entropy plus an 8-bit checksum),
 * shown once at setup. It is the only way back in if the PIN is forgotten.
 */
class RecoveryPhrase(private val words: List<String>) {
    init { require(words.size == 2048) { "Word list must have 2048 words" } }
    private val index = words.withIndex().associate { it.value to it.index }

    fun generate(): List<String> = fromEntropy(Crypto.randomBytes(32))

    fun fromEntropy(entropy: ByteArray): List<String> {
        require(entropy.size == 32)
        val checksum = Crypto.sha256(entropy)[0]
        val bits = BooleanArray(264)
        for (i in 0 until 256) bits[i] = (entropy[i / 8].toInt() shr (7 - i % 8)) and 1 == 1
        for (i in 0 until 8) bits[256 + i] = (checksum.toInt() shr (7 - i)) and 1 == 1
        return (0 until 24).map { w ->
            var idx = 0
            for (b in 0 until 11) idx = (idx shl 1) or (if (bits[w * 11 + b]) 1 else 0)
            words[idx]
        }
    }

    /** Returns null if a word is unknown or the checksum fails, so typos are caught before Argon2 runs. */
    fun toEntropy(phrase: List<String>): ByteArray? {
        if (phrase.size != 24) return null
        val bits = BooleanArray(264)
        phrase.forEachIndexed { w, word ->
            val idx = index[word.lowercase().trim()] ?: return null
            for (b in 0 until 11) bits[w * 11 + b] = (idx shr (10 - b)) and 1 == 1
        }
        val entropy = ByteArray(32)
        for (i in 0 until 256) if (bits[i]) entropy[i / 8] = (entropy[i / 8].toInt() or (1 shl (7 - i % 8))).toByte()
        var cs = 0
        for (i in 0 until 8) cs = (cs shl 1) or (if (bits[256 + i]) 1 else 0)
        return if ((Crypto.sha256(entropy)[0].toInt() and 0xFF) == cs) entropy else null
    }

    fun isWord(w: String) = index.containsKey(w.lowercase().trim())
    fun suggestions(prefix: String) = if (prefix.length < 2) emptyList() else words.filter { it.startsWith(prefix.lowercase()) }.take(4)

    fun normalise(raw: String): List<String> = raw.lowercase().split(Regex("[\\s,]+")).filter { it.isNotBlank() }

    val wordList: List<String> get() = words
}
