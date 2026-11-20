package io.github.digorydoo.goigoi.compiler.writer

import ch.digorydoo.kutils.json.stringify
import io.github.digorydoo.goigoi.compiler.vocab.CompilerVocab
import io.github.digorydoo.goigoi.compiler.vocab.CompilerWord
import java.io.File
import java.io.FileWriter

class WordIndexWriter(private val vocab: CompilerVocab) {
    /**
     * The word index is used by jwotd/goigoi-find-missing.sh to iterate over Goigoi words.
     */
    fun writeWordIndex(file: File) {
        FileWriter(file).use { writer ->
            writer.write("[\n")
            // goigoi-find-missing must find the word even if it's hidden in Goigoi
            vocab.forEachWord { w ->
                writeWord(w, writer)
            }
            writer.write("null]\n")
        }
    }

    private fun writeWord(word: CompilerWord, writer: FileWriter) {
        val body = arrayOf(
            // If kanji and kana are the same, this is a kana-only word, so we suppress the redundant string. However,
            // we emit the kanji even if usuallyInKana is true, otherwise goigoi-find-missing would no longer find it.
            "\"k\":${stringify(if (word.kanji == word.kana) "" else word.kanji)}",
            "\"n\":${stringify(word.kana)}",
            "\"r\":${stringify(word.romaji)}",
            "\"t\":${stringify(word.translation.en)}",
            "\"l\":${stringify(word.level?.toString() ?: "-")}",
        ).joinToString(",")

        writer.write("{$body},\n")
    }
}
