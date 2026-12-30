package com.collector.inventory.domain.validation

import java.text.Normalizer
import java.util.Locale

object Normalization {
    private val whitespace = Regex("\\s+")

    private fun nfc(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFC)

    /** Trim + collapse internal whitespace; used for names and tags (parity with backend). */
    fun collapseTrim(value: String): String = nfc(value).trim().replace(whitespace, " ")

    /** Normalized identity key for uniqueness (case-insensitive, Unicode-aware). */
    fun key(value: String): String = collapseTrim(value).lowercase(Locale.ROOT)

    /** Lowercased search aid; preserves interior whitespace. */
    fun search(value: String): String = nfc(value).lowercase(Locale.ROOT)

    /** Single-line trim used for item name (backend trims only). */
    fun trimName(value: String): String = value.trim()
}
