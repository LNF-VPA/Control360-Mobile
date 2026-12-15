package com.tecsup.control360mobile

import com.tecsup.control360mobile.domain.Customer
import com.tecsup.control360mobile.viewmodel.DraftLine
import com.tecsup.control360mobile.viewmodel.OrderDraft
import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal

class DemoOrderTest {

    // Prueba subtotal por línea y total del pedido
    @Test
    fun subtotalAndTotal() {
        val a = DraftLine(1, "A1", "Prod A", "12.50", 10, "2")
        val b = DraftLine(2, "B1", "Prod B", "20.00", 5, "3")
        val draft = OrderDraft(lines = listOf(a, b))

        assertEquals(0, BigDecimal("25.00").compareTo(a.subtotal))
        assertEquals(0, BigDecimal("60.00").compareTo(b.subtotal))
        assertEquals(0, BigDecimal("85.00").compareTo(draft.total))
    }

    // Valida errores de cantidad en 0, vacía y mayor al stock
    @Test
    fun invalidQuantitiesProduceErrorsAndBlockSubmit() {
        val customer = Customer(id = 1L, name = "Cliente Demo", document = "12345678")
        val zeroLine = DraftLine(1, "A1", "Prod A", "10.00", 5, "0")
        val overStockLine = DraftLine(2, "B1", "Prod B", "15.00", 3, "4")
        val emptyLine = DraftLine(3, "C1", "Prod C", "8.00", 10, "")

        assertNotNull(zeroLine.quantityError())
        assertNotNull(overStockLine.quantityError())
        assertNotNull(emptyLine.quantityError())

        val invalidDraft = OrderDraft(customer = customer, lines = listOf(zeroLine, overStockLine))
        assertFalse(invalidDraft.valid)

        val validLine = DraftLine(1, "A1", "Prod A", "10.00", 5, "2")
        val validDraft = OrderDraft(customer = customer, lines = listOf(validLine))
        assertTrue(validDraft.valid)
        assertNull(validLine.quantityError())
    }
}