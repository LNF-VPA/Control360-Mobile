package com.tecsup.control360mobile

import com.tecsup.control360mobile.viewmodel.DraftLine
import com.tecsup.control360mobile.viewmodel.OrderDraft
import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal

class DemoOrderTest {

    @Test
    fun subtotalAndTotal() {
        val a = DraftLine(1, "A1", "Prod A", "12.50", 10, "2")
        val b = DraftLine(2, "B1", "Prod B", "20.00", 5, "3")
        val draft = OrderDraft(lines = listOf(a, b))

        assertEquals(0, BigDecimal("25.00").compareTo(a.subtotal))
        assertEquals(0, BigDecimal("60.00").compareTo(b.subtotal))
        assertEquals(0, BigDecimal("85.00").compareTo(draft.total))
    }
}