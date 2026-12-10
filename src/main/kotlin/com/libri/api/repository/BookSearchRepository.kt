package com.libri.api.repository

import org.springframework.data.domain.Pageable
import org.springframework.data.domain.Sort
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component

@Component
class BookSearchRepository(
    private val jdbc: JdbcClient,
) {
    fun findIsbns(
        query: String,
        source: String?,
        verified: Boolean?,
        pageable: Pageable,
    ): List<String> {
        val search = searchFor(query, source, verified)
        val order = orderBy(pageable.sort) ?: search.relevance
        return jdbc
            .sql("SELECT isbn FROM books WHERE ${search.where} ORDER BY $order, isbn LIMIT :limit OFFSET :offset")
            .params(search.params)
            .param("limit", pageable.pageSize)
            .param("offset", pageable.offset)
            .query(String::class.java)
            .list()
            .filterNotNull()
    }

    fun count(
        query: String,
        source: String?,
        verified: Boolean?,
    ): Long {
        val search = searchFor(query, source, verified)
        return jdbc
            .sql("SELECT count(1) FROM books WHERE ${search.where}")
            .params(search.params)
            .query(Long::class.java)
            .single()
    }

    private fun searchFor(
        query: String,
        source: String?,
        verified: Boolean?,
    ): Search {
        val exact = Search(query, source, verified, fuzzy = false)
        val found =
            jdbc
                .sql("SELECT count(1) FROM (SELECT 1 FROM books WHERE ${exact.where} LIMIT $ENOUGH_EXACT) AS found")
                .params(exact.params)
                .query(Long::class.java)
                .single()
        return if (found >= ENOUGH_EXACT) exact else Search(query, source, verified, fuzzy = true)
    }

    private class Search(
        query: String,
        source: String?,
        verified: Boolean?,
        private val fuzzy: Boolean,
    ) {
        private val words =
            query
                .lowercase()
                .replace('ё', 'е')
                .split(SEPARATORS)
                .filter { it.isNotEmpty() }

        private val longWords =
            words
                .filter { it.length >= 3 }
                .take(MAX_WORDS)
                .map { it.take(MAX_WORD_LENGTH) }
        private val shortWords = words.filter { it.length < 3 }.take(MAX_WORDS)

        private val swaps =
            longWords.map { word ->
                if (!fuzzy || word.length <= 3) {
                    emptyList()
                } else {
                    (0 until word.lastIndex)
                        .map { word.substring(0, it) + word[it + 1] + word[it] + word.substring(it + 2) }
                        .filter { it != word }
                }
            }

        val params: Map<String, Any> =
            buildMap {
                put("phrase", words.joinToString(" "))
                put("prefix", words.joinToString(" ") + "%")
                longWords.forEachIndexed { i, word ->
                    put("word$i", word)
                    put("like$i", "%$word%")
                    swaps[i].forEachIndexed { j, swap -> put("swap${i}_$j", "%$swap%") }
                }
                shortWords.forEachIndexed { i, word -> put("start$i", "\\m$word") }
                source?.let { put("source", it) }
                verified?.let { put("verified", it) }
            }

        val where =
            listOfNotNull(
                when {
                    words.isEmpty() -> "false"
                    longWords.isEmpty() -> "search_text LIKE :prefix"
                    else -> longWords.indices.joinToString(" AND ", transform = ::match)
                },
                source?.let { "source_name = :source" },
                verified?.let { "verified = :verified" },
            ).joinToString(" AND ")

        private fun swapped(i: Int) = swaps[i].indices.map { "search_text LIKE :swap${i}_$it" }

        private fun match(i: Int): String {
            val exact = "search_text LIKE :like$i"
            if (!fuzzy || longWords[i].length <= 3) return exact
            return (listOf(exact, ":word$i <% search_text") + swapped(i)).joinToString(" OR ", "(", ")")
        }

        private fun score(i: Int): String {
            val similarity = "word_similarity(:word$i, search_text)"
            if (swaps[i].isEmpty()) return similarity
            return "GREATEST($similarity, CASE WHEN ${swapped(i).joinToString(" OR ")} THEN 0.9 ELSE 0 END)"
        }

        private val inSeries =
            "regexp_replace(translate(lower(series), 'ё', 'е'), '[^[:alnum:]]+', ' ', 'g') ~ ('\\m' || :phrase || '\\M')"

        val relevance =
            listOfNotNull(
                "CASE WHEN $inSeries THEN series END",
                "CASE WHEN $inSeries THEN series_index END",
                "(search_text LIKE :prefix) DESC",
                (
                    (if (fuzzy) longWords.indices.map(::score) else emptyList()) +
                        shortWords.indices.map { "(search_text ~ :start$it)::int" }
                ).takeIf { it.isNotEmpty() }
                    ?.joinToString(" + ", postfix = " DESC"),
                "similarity(translate(title, 'Ёё', 'Ее'), :phrase) DESC",
            ).joinToString()
    }

    private fun orderBy(sort: Sort): String? =
        sort
            .toList()
            .map {
                val column = requireNotNull(SEARCH_SORT_COLUMNS[it.property]) { "Cannot sort by ${it.property}" }
                "$column ${it.direction}"
            }.takeIf { it.isNotEmpty() }
            ?.joinToString()
}

private val SEPARATORS = Regex("[^\\p{L}\\p{M}\\p{N}]+")
private const val MAX_WORDS = 8
private const val MAX_WORD_LENGTH = 40
private const val ENOUGH_EXACT = 10
private val SEARCH_SORT_COLUMNS =
    mapOf(
        "isbn" to "isbn",
        "title" to "title",
        "authors" to "authors",
        "sourceName" to "source_name",
        "verified" to "verified",
    )
