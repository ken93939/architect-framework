package com.kenkwok.architect.example.repository

import com.kenkwok.architect.example.domain.TicketReservationEntity
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

interface TicketReservationRepository : JpaRepository<TicketReservationEntity, UUID>
