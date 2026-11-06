package io.github.digorydoo.goigoi.compiler.check

import ch.digorydoo.kutils.cjk.*
import ch.digorydoo.kutils.cjk.JLPTLevel.Companion.toJLPTLevelOrNull
import io.github.digorydoo.goigoi.compiler.CheckFailed
import io.github.digorydoo.goigoi.compiler.KanjiLevels
import io.github.digorydoo.goigoi.compiler.Options
import io.github.digorydoo.goigoi.compiler.vocab.CompilerPhraseOrSentence
import io.github.digorydoo.goigoi.compiler.vocab.CompilerVocab
import io.github.digorydoo.goigoi.compiler.vocab.CompilerWord
import kotlin.math.min

class Checker(
    private val vocab: CompilerVocab,
    private val kanjiLevels: KanjiLevels,
    private val readings: Map<String, MutableSet<String>>,
    private val options: Options,
) {
    private val topicChecker = TopicChecker()
    private val unytChecker = UnytChecker()
    private val wordChecker = WordChecker()
    private val wordLinkChecker = WordLinkChecker()
    private val phraseOrSentenceChecker = PhraseOrSentenceChecker()

    fun check() {
        checkVocab()
        checkSchoolYears()
        checkVisuallySimilarKanjis()
        checkRequiredManualKanjiLevels()
        checkKanjisInPhrasesAndSentences()
        checkUsuallyInKana()
        checkConsistentKanjiLevels()
        checkKanjiByFreq()
    }

    private fun checkVocab() {
        var count = 0

        for (topic in vocab.topics) {
            try {
                topicChecker.check(topic)

                for (unyt in topic.unyts) {
                    try {
                        unytChecker.check(unyt, topic)

                        for (section in unyt.sections) {
                            for (word in section.words) {
                                try {
                                    wordChecker.check(word, unyt)

                                    for (phrase in word.phrases) {
                                        try {
                                            phraseOrSentenceChecker.check(phrase, word, unyt)
                                        } catch (e: Exception) {
                                            throw CheckFailed("$phrase:\n${e.message?.prependIndent("   ")}", e)
                                        }
                                    }

                                    for (sentence in word.sentences) {
                                        try {
                                            phraseOrSentenceChecker.check(sentence, word, unyt)
                                        } catch (e: Exception) {
                                            throw CheckFailed("$sentence:\n${e.message?.prependIndent("   ")}", e)
                                        }
                                    }

                                    for (link in word.links) {
                                        try {
                                            wordLinkChecker.check(link, word, unyt, vocab)
                                        } catch (e: Exception) {
                                            throw CheckFailed("$link:\n${e.message?.prependIndent("   ")}", e)
                                        }
                                    }
                                } catch (e: Exception) {
                                    throw CheckFailed("$word:\n${e.message?.prependIndent("   ")}", e)
                                }

                                if (options.quiet && count++ % 400 == 0) print(".")
                            }
                        }
                    } catch (e: Exception) {
                        throw CheckFailed("$unyt:\n${e.message?.prependIndent("   ")}", e)
                    }
                }
            } catch (e: Exception) {
                throw CheckFailed("$topic:\n${e.message?.prependIndent("   ")}", e)
            }
        }
    }

    private fun checkSchoolYears() {
        val schoolYearsMap = mutableMapOf<Char, Int>()

        for ((year, kanjis) in vocab.kanjiBySchoolYear) {
            for (kanji in kanjis) {
                schoolYearsMap[kanji] = year
            }
        }

        for (level in JLPTLevel.entries) {
            val errors = mutableListOf<String>()

            for (kanji in kanjiLevels.get(level)) {
                val year = schoolYearsMap[kanji]

                if (year == null && level.isEasierThan(JLPTLevel.N2)) {
                    errors += "Kanji $kanji is not in any schoolyear and should be at least N2 or harder"
                } else if (year != null && level.isMoreDifficultThan(JLPTLevel.N2)) {
                    errors += "Kanji $kanji is taught in school and should be at least N2 or easier"
                }
            }

            if (errors.isNotEmpty()) {
                throw CheckFailed(errors.joinToString("\n"))
            }
        }
    }

    private fun checkRequiredManualKanjiLevels() {
        val n5KanjisMissing = mutableSetOf<Char>()
        val n4KanjisMissing = mutableSetOf<Char>()

        vocab.forEachWord { word ->
            if (word.level == JLPTLevel.N5 || word.level == JLPTLevel.N4) {
                val withoutManualLevel = word.kanji.filter { c ->
                    c.isCJKNotKana() && !vocab.manualKanjiLevels.any { (_, kanjis) ->
                        kanjis.contains(c)
                    }
                }

                if (withoutManualLevel.isNotEmpty()) {
                    println(word.toPrettyString(withRomaji = true, withLvl = true, withKanjiKanaSeparated = true))

                    when (word.level) {
                        JLPTLevel.N5 -> n5KanjisMissing.addAll(withoutManualLevel.toList())
                        JLPTLevel.N4 -> n4KanjisMissing.addAll(withoutManualLevel.toList())
                        else -> throw CheckFailed("Internal error: Unexpected level ${word.level}")
                    }
                }
            }
        }

        if (n5KanjisMissing.isNotEmpty()) {
            throw CheckFailed("Kanjis of N5-rated words missing from manual index: ${n5KanjisMissing.joinToString("")}")
        }

        if (n4KanjisMissing.isNotEmpty()) {
            throw CheckFailed("Kanjis of N4-rated words missing from manual index: ${n4KanjisMissing.joinToString("")}")
        }
    }

    private fun checkKanjisInPhrasesAndSentences() {
        vocab.forEachWord { word ->
            word.phrases.forEach { checkKanjis(it, "Phrase") }
            word.sentences.forEach { checkKanjis(it, "Sentence") }
        }
    }

    private fun checkKanjis(s: CompilerPhraseOrSentence, what: String) {
        FuriganaIterator(s.primaryForm.raw).forEach { range ->
            val errorCtx = "${what}\n   ${s.primaryForm.kanji}\n   ${s.romaji}"
            val kanji = range.primaryText.toString()
            val kana = range.secondaryText.toString()

            if (kanji.isEmpty()) {
                throw CheckFailed("${errorCtx}\nFirst part of furigana is empty!")
            }

            if (kana.isEmpty()) {
                throw CheckFailed("${errorCtx}\nSecond part of furigana is empty!")
            }

            if (kanji != "々") {
                val entry = readings[kana]
                    ?: readings[kana.toHiragana()]
                    ?: readings[kana.toKatakana()]
                    ?: throw CheckFailed(
                        "${errorCtx}\n${what} uses a reading ($kana) that does not match any known kanji"
                    )

                if (!entry.contains(kanji)) {
                    throw CheckFailed(
                        "${errorCtx}\n${what} uses a reading ($kana) that does not match the kanji $kanji"
                    )
                }
            }
        }
    }

    private fun checkUsuallyInKana() {
        // data classes implicitly declare component1() and component2()
        data class WordAndKanjis(val word: CompilerWord, val kanjis: Set<Char>)

        fun CompilerWord.isAtLeastN1() =
            level?.isEasierThan(JLPTLevel.Nx) ?: true

        fun Char.isAtLeastN1() =
            kanjiLevels.findLevelOf(this)?.isEasierThan(JLPTLevel.Nx) ?: false

        val maybeUsuallyInKana = mutableListOf<WordAndKanjis>()

        vocab.forEachVisibleWord { word ->
            if (!word.usuallyInKana && word.isAtLeastN1()) {
                val difficultKanjis = word.primaryForm.kanji
                    .filter { it.isCJKNotKana() && it != '〜' && !it.isAtLeastN1() }
                    .toSet()

                if (difficultKanjis.isNotEmpty()) {
                    maybeUsuallyInKana.add(WordAndKanjis(word, difficultKanjis))
                }
            }
        }

        if (maybeUsuallyInKana.isNotEmpty()) {
            maybeUsuallyInKana.forEach { (word, kanjis) ->
                val w = word.toPrettyString(withRomaji = true, withLvl = true, withKanjiKanaSeparated = true)
                val k = kanjis.joinToString()
                println("$w has difficult kanji $k")
            }
            throw CheckFailed("${maybeUsuallyInKana.size} words use difficult kanjis, but not marked as usuallyInKana")
        }
    }

    private fun checkConsistentKanjiLevels() {
        class WordAndKanjiLevel(val word: CompilerWord) {
            val kanjiLevel = word.primaryForm.kanji
                .filter { it.isCJKNotKana() && it != '〜' }
                .map { (kanjiLevels.findLevelOf(it) ?: JLPTLevel.Nx).toInt() }
                .maxOrNull()
                ?.toJLPTLevelOrNull()

            override fun toString() =
                word.toPrettyString(withId = true, withKanjiKanaSeparated = true, withLvl = true) +
                    " word using $kanjiLevel kanji"
        }

        class Problem(val wordMinLevel: JLPTLevel, val w1: WordAndKanjiLevel, val w2: WordAndKanjiLevel)

        val wordsByReadings = mutableMapOf<String, MutableList<CompilerWord>>()

        vocab.forEachVisibleWord { word ->
            if (!word.usuallyInKana) {
                wordsByReadings
                    .getOrPut(word.kana) { mutableListOf() }
                    .add(word)
            }
        }

        val problems = mutableMapOf<String, Problem>()

        wordsByReadings.forEach { (_, wordsWithSameReading) ->
            if (wordsWithSameReading.size > 1) {
                val list = wordsWithSameReading
                    .map { WordAndKanjiLevel(it) }
                    .sortedByDescending { it.kanjiLevel?.toInt() ?: 0 }

                for (i in list.indices) {
                    val wi = list[i]

                    for (j in i - 1 downTo 0) {
                        val wj = list[j]

                        if (wi.word.id != wj.word.id) {
                            val wordMinLevel = min(wi.word.level?.toInt() ?: 0, wj.word.level?.toInt() ?: 0)
                                .toJLPTLevelOrNull() ?: JLPTLevel.Nx

                            // If kanjiLevel is null, the word is just given by kana.
                            val iKanjiDifficult = wi.kanjiLevel?.isMoreDifficultThan(wordMinLevel) == true
                            val jKanjiDifficult = wj.kanjiLevel?.isMoreDifficultThan(wordMinLevel) == true

                            if (iKanjiDifficult && jKanjiDifficult) {
                                val id = "${wi.word.id}/${wj.word.id}"
                                problems[id] = Problem(wordMinLevel, wi, wj) // using a map to get rid of duplicates
                            }
                        }
                    }
                }
            }
        }

        if (problems.isNotEmpty()) {
            problems.forEach { (_, problem) ->
                println("Confusing to learners of ${problem.wordMinLevel}, because they do not know all the kanjis:")
                println("   ${problem.w1}")
                println("   ${problem.w2}")
            }
            throw CheckFailed("Kanji level mismatch, see above")
        }
    }

    private fun checkVisuallySimilarKanjis() {
        val notInKanjiByFreq = mutableSetOf<Char>()
        val allowedEvenIfNotInKanjiByFreq = arrayOf('龍', '々')
        val allKanjisMentioned = mutableSetOf<Char>()
        val discouragedKana = "カエロタニハ"

        vocab.visuallySimilar.forEach { kanjis ->
            if (kanjis.length < 2) {
                throw CheckFailed("visually_similar entry needs to mention at least two kanjis")
            } else if (kanjis.length >= 7) {
                throw CheckFailed("visually_similar entry should be split into two: $kanjis")
            }

            val badPairs = arrayOf(Pair('末', '未'))

            badPairs.forEach { (a, b) ->
                if (kanjis.contains(a) && kanjis.contains(b)) {
                    throw CheckFailed(
                        "Do not put $a and $b into the same visually_similar group, because they're too similar"
                    )
                }
            }

            kanjis.forEachIndexed { idx, kanji ->
                if (kanji.isHiragana()) {
                    throw CheckFailed(
                        "Do not use hiragana in visually_similar groups, because they create ambiguities: $kanjis"
                    )
                }

                if (!kanji.isCJKNotKana() && !kanji.isKatakana()) {
                    throw CheckFailed(
                        "visually_similar group contains character that is neither kanji nor kana: $kanji"
                    )
                }

                if (discouragedKana.contains(kanji)) {
                    throw CheckFailed(
                        "Do not use these kana characters, because there are kanji that look the same: $kanji"
                    )
                }

                for (followingIdx in idx + 1 ..< kanjis.length) {
                    if (kanjis[followingIdx] == kanji) {
                        throw CheckFailed("Kanji is mentioned more than once in same visually_similar group: $kanji")
                    }
                }

                if (allKanjisMentioned.contains(kanji)) {
                    throw CheckFailed("Multiple visually_similar entries mention this kanji: $kanji")
                }

                allKanjisMentioned.add(kanji)

                if (
                    !vocab.kanjiByFreq.contains(kanji) &&
                    !allowedEvenIfNotInKanjiByFreq.contains(kanji) &&
                    !kanji.isHiragana() &&
                    !kanji.isKatakana()
                ) {
                    notInKanjiByFreq.add(kanji)
                }
            }
        }

        if (notInKanjiByFreq.isNotEmpty()) {
            throw CheckFailed(
                "visually_similar mentions character(s) that are not part of the list of kanji by " +
                    "frequency. Using non-Japanese characters may lead to missing glyph problems in Goigoi.\n" +
                    "Offending characters: ${notInKanjiByFreq.joinToString(", ")}"
            )
        }
    }

    private fun checkKanjiByFreq() {
        val kanjis = mutableSetOf<Char>()

        for (kanji in vocab.kanjiByFreq) {
            if (kanjis.contains(kanji)) {
                throw CheckFailed("Kanji $kanji appears more than once in the list of <freq>.")
            }
            kanjis.add(kanji)
        }
    }
}
