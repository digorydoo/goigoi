package io.github.digorydoo.goigoi.compiler.writer

import ch.digorydoo.kutils.json.stringify
import io.github.digorydoo.goigoi.compiler.vocab.CompilerPhraseOrSentence
import io.github.digorydoo.goigoi.compiler.vocab.CompilerVocab
import java.io.File
import java.io.FileWriter

class PhraseSentenceIndexWriter(private val vocab: CompilerVocab) {
    /**
     * The phrase index is used by Sites/api/search.php to include Goigoi phrases in the search results.
     */
    fun writePhraseIndex(file: File) {
        FileWriter(file).use { writer ->
            writer.write("[\n")
            // Only phrases from visible words should appear in the index
            vocab.forEachVisibleWord { w ->
                w.phrases.forEach { phrase ->
                    writePhraseOrSentence(phrase, writer)
                }
            }
            writer.write("null]\n")
        }
    }

    /**
     * The sentence index is used by Sites/api/search.php to include Goigoi sentences in the search results.
     */
    fun writeSentenceIndex(file: File) {
        FileWriter(file).use { writer ->
            writer.write("[\n")
            // Only sentences from visible words should appear in the index
            vocab.forEachVisibleWord { w ->
                w.sentences.forEach { sentence ->
                    writePhraseOrSentence(sentence, writer)
                }
            }
            writer.write("null]\n")
        }
    }

    private fun writePhraseOrSentence(phrase: CompilerPhraseOrSentence, writer: FileWriter) {
        val body = arrayOf(
            "\"jp\":${stringify(phrase.kanji)}",
            "\"en\":${stringify(phrase.translation.en)}",
            "\"o\":\"goigoi\"",
        ).joinToString(",")

        writer.write("{$body},\n")
    }
}
