package com.tecsup.control360mobile.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import com.tecsup.control360mobile.data.repository.attempt
import com.tecsup.control360mobile.domain.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.util.UUID

internal class OrderProductsViewModel(repository: Control360Repository) :
    PagedViewModel<String, Product>("", { query, page -> repository.products(query, null, false, page) })

internal class OrderCustomersViewModel(repository: Control360Repository) :
    PagedViewModel<String, Customer>("", { query, page -> Read(repository.customers(query, page)) })

internal data class DraftLine(
    val productId: Long,
    val sku: String,
    val name: String,
    val price: String,
    val stock: Int,
    val quantity: String = "1",
) {
    // Subtotal de la línea según precio y cantidad
    val subtotal: BigDecimal
        get() {
            val p = price.toBigDecimalOrNull() ?: BigDecimal.ZERO
            val q = (quantity.toIntOrNull() ?: 0).coerceAtLeast(0).toBigDecimal()
            return p * q
        }

    // Error de cantidad: vacía/no numérica, <= 0 o mayor al stock
    fun quantityError(): String? {
        val qty = quantity.toIntOrNull() ?: return "Ingresa una cantidad mayor a 0"
        val maxQty = minOf(stock, 99_999)
        return when {
            qty <= 0 -> "La cantidad debe ser mayor a 0"
            qty > maxQty -> "Máximo disponible: $maxQty"
            else -> null
        }
    }
}

internal data class OrderDraft(
    val customer: Customer? = null,
    val lines: List<DraftLine> = emptyList(),
    val requestKey: String? = null,
) {
    // Pedido válido solo si hay cliente, líneas y ninguna línea tiene error de cantidad
    val valid: Boolean get() = customer != null && lines.isNotEmpty() && lines.all { it.quantityError() == null }

    // Suma bruta de todas las líneas antes del descuento
    val rawTotal: BigDecimal get() = lines.sumOf { it.subtotal }

    // 10% de descuento cuando el subtotal bruto supera S/ 500
    val discount: BigDecimal
        get() = if (rawTotal > BigDecimal("500")) {
            rawTotal.multiply(BigDecimal("0.10"))
        } else {
            BigDecimal.ZERO
        }

    // Total final del pedido aplicando el descuento si corresponde
    val total: BigDecimal get() = rawTotal - discount
}

internal data class NewOrderUi(
    val draft: OrderDraft,
    val sending: Boolean = false,
    val savingCustomer: Boolean = false,
    val customerError: String? = null,
    val error: String? = null,
    val createdId: Long? = null,
)

internal class NewOrderViewModel(
    private val repository: Control360Repository,
    private val saved: SavedStateHandle,
) : ViewModel() {
    private val gson = Gson()
    private val restored = saved.get<String>("draft")?.let { gson.fromJson(it, OrderDraft::class.java) }
    private val _state = MutableStateFlow(NewOrderUi(restored ?: OrderDraft()))
    val state = _state.asStateFlow()

    fun customer(customer: Customer) = edit { it.copy(customer = customer.copy(document = "")) }

    fun clearCustomerError() {
        _state.value = _state.value.copy(customerError = null)
    }

    fun saveCustomer(input: CustomerInput) {
        val current = _state.value
        if (current.savingCustomer || current.sending || current.draft.requestKey != null || current.createdId != null) return
        _state.value = current.copy(savingCustomer = true, customerError = null)
        viewModelScope.launch {
            attempt { repository.createCustomer(input) }.fold(
                onSuccess = { customer ->
                    _state.value = _state.value.copy(savingCustomer = false)
                    this@NewOrderViewModel.customer(customer)
                },
                onFailure = { error ->
                    _state.value = _state.value.copy(savingCustomer = false, customerError = error.toUiMessage())
                },
            )
        }
    }

    fun add(product: Product) = edit { draft ->
        if (!product.active || product.stock < 1 || draft.lines.size >= 30 ||
            draft.lines.any { it.productId == product.id }) draft
        else draft.copy(lines = draft.lines + DraftLine(product.id, product.sku, product.name, product.price, product.stock))
    }

    fun quantity(productId: Long, value: String) = edit { draft ->
        draft.copy(lines = draft.lines.map { if (it.productId == productId) it.copy(quantity = value) else it })
    }

    fun remove(productId: Long) = edit { draft -> draft.copy(lines = draft.lines.filterNot { it.productId == productId }) }

    private fun edit(change: (OrderDraft) -> OrderDraft) {
        val current = _state.value
        if (current.sending || current.draft.requestKey != null || current.createdId != null) return
        val draft = change(current.draft)
        store(draft)
        _state.value = current.copy(draft = draft, error = null)
    }

    fun submit() {
        val current = _state.value
        val draft = current.draft
        if (current.sending || current.savingCustomer || current.createdId != null || !draft.valid) return
        val key = draft.requestKey ?: UUID.randomUUID().toString()
        val submitted = draft.copy(requestKey = key)
        store(submitted)
        _state.value = current.copy(draft = submitted, sending = true, error = null)
        viewModelScope.launch {
            val request = OrderSubmission(key, checkNotNull(draft.customer).id, draft.lines.map {
                OrderLine(it.productId, checkNotNull(it.quantity.toIntOrNull()))
            })
            attempt { repository.createOrder(request) }.fold(
                onSuccess = {
                    store(OrderDraft())
                    _state.value = NewOrderUi(OrderDraft(), createdId = it.id)
                },
                onFailure = { error ->
                    val status = (error as? OperationError)?.status
                    val retry = status == null || status >= 500 || status == 408 || status == 429
                    val next = if (retry) submitted else draft.copy(requestKey = null)
                    store(next)
                    _state.value = NewOrderUi(
                        next,
                        error = if (retry) "El envío no se pudo confirmar. Reintenta el mismo pedido para evitar duplicados. ${error.toUiMessage()}"
                        else error.toUiMessage(),
                    )
                },
            )
        }
    }

    private fun store(draft: OrderDraft) {
        saved["draft"] = gson.toJson(draft)
    }
}