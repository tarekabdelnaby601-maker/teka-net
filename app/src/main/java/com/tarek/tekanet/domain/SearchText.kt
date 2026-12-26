package com.tarek.tekanet.domain

/** Search that matches any part of a name, ignoring spaces, harakat and Arabic letter forms. */
object SearchText {
    fun normalize(value: String): String = buildString {
        for (c in value.lowercase()) {
            when {
                c.isWhitespace() || c == '\u0640' || c in '\u064B'..'\u065F' -> Unit
                c == 'أ' || c == 'إ' || c == 'آ' -> append('ا')
                c == 'ة' -> append('ه')
                c == 'ى' -> append('ي')
                else -> append(c)
            }
        }
    }

    fun matches(query: String, vararg fields: String): Boolean {
        val q = normalize(query)
        return q.isEmpty() || fields.any { normalize(it).contains(q) }
    }
}
