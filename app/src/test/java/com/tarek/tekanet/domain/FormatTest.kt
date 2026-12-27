package com.tarek.tekanet.domain

import com.tarek.tekanet.R
import com.tarek.tekanet.core.UiText
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Sizes in steps of 1000, and the printed form.
 *
 * The unit is the whole point: with 1024 the same byte count read 7.4% lower here than on
 * the phone's own data screen, and a quota typed as 50 جيجا was enforced at 53.7 GB. The
 * text is a UiText now, so what is asserted is the resource and the number it carries.
 */
class FormatTest {

    private fun size(id: Int, number: String) = UiText.Res(id, listOf(number))

    @Test
    fun `bytes below a thousand are bytes`() {
        assertEquals(size(R.string.size_bytes, "0"), Size.format(0))
        assertEquals(size(R.string.size_bytes, "999"), Size.format(999))
    }

    @Test
    fun `a thousand bytes is one kilo`() {
        assertEquals(size(R.string.size_kilo, "1.0"), Size.format(1_000))
        assertEquals(size(R.string.size_kilo, "1.5"), Size.format(1_500))
    }

    @Test
    fun `a thousand kilos is one mega, not 1024`() {
        assertEquals(size(R.string.size_mega, "1.0"), Size.format(1_000_000))
        assertEquals(size(R.string.size_giga, "1.0"), Size.format(1_000_000_000))
    }

    @Test
    fun `999 point 5 rounds up into the next unit`() {
        // 999,500 bytes printed "1000.0 كيلو" beside Android's own "1000 kB".
        assertEquals(size(R.string.size_mega, "1.0"), Size.format(999_500))
    }

    @Test
    fun `a byte count that rounds to 999 point 4 stays in its unit`() {
        assertEquals(size(R.string.size_kilo, "999"), Size.format(999_400))
    }

    @Test
    fun `at a hundred the precision drops to whole numbers`() {
        // The precision follows the rounded value, so 99.95 prints 100.0 and 100 prints 100.
        assertEquals(size(R.string.size_kilo, "99.9"), Size.format(99_900))
        assertEquals(size(R.string.size_kilo, "100"), Size.format(100_000))
        assertEquals(size(R.string.size_kilo, "999"), Size.format(999_000))
    }

    @Test
    fun `the biggest unit is not stepped past`() {
        assertEquals(size(R.string.size_tera, "1000"), Size.format(1_000_000_000_000_000))
    }
}
