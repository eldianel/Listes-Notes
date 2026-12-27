package com.eldianel.listesnotes.core

import com.eldianel.listesnotes.data.*
import com.eldianel.listesnotes.data.TextStyleKind.*
import org.junit.Assert.*
import org.junit.Test

class RichTextTest {
    @Test fun `bold then unbold the middle splits the span`() {
        val bold = RichText.toggle(emptyList(), 0, 10, BOLD)
        assertEquals(listOf(TextSpan(0, 10, BOLD)), bold)
        assertEquals(listOf(TextSpan(0, 3, BOLD), TextSpan(6, 10, BOLD)), RichText.toggle(bold, 3, 6, BOLD))
    }
    @Test fun `partly bold selection becomes fully bold`() {
        assertEquals(listOf(TextSpan(0, 8, BOLD)), RichText.toggle(listOf(TextSpan(0, 4, BOLD)), 2, 8, BOLD))
    }
    @Test fun `styles are independent`() {
        val s = RichText.toggle(listOf(TextSpan(0, 4, BOLD)), 0, 4, STRIKE)
        assertTrue(RichText.isActive(s, 0, 4, BOLD)); assertTrue(RichText.isActive(s, 1, 3, STRIKE))
        assertFalse(RichText.isActive(s, 0, 5, BOLD))
    }
    @Test fun `new color replaces old one, null restores default`() {
        val s = RichText.setColor(listOf(TextSpan(0, 9, COLOR, 1)), 3, 6, 2)
        assertEquals(listOf(TextSpan(0, 3, COLOR, 1), TextSpan(3, 6, COLOR, 2), TextSpan(6, 9, COLOR, 1)), s)
        assertEquals(emptyList<TextSpan>(), RichText.setColor(s, 0, 9, null))
    }
    @Test fun `empty selection changes nothing`() = assertEquals(emptyList<TextSpan>(), RichText.toggle(emptyList(), 4, 4, BOLD))
}
