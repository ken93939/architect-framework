package com.kenkwok.architect.example.saga

enum class TicketPurchaseState { STARTED, AWAITING_PAYMENT, AWAITING_TICKET, RELEASING_SEAT, COMPLETED, FAILED }
