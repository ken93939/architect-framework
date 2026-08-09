package com.kenkwok.architect.example.saga

sealed interface TicketPurchaseEvent {
	class SeatReserved : TicketPurchaseEvent

	class PaymentAuthorized : TicketPurchaseEvent

	class PaymentRejected : TicketPurchaseEvent

	class TicketIssued : TicketPurchaseEvent

	class SeatReleased : TicketPurchaseEvent
}
