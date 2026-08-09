package com.kenkwok.architect.example

import com.kenkwok.architect.example.domain.TicketReservationEntity
import com.kenkwok.architect.example.repository.TicketReservationRepository
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.persistence.autoconfigure.EntityScan
import org.springframework.boot.runApplication
import org.springframework.data.jpa.repository.config.EnableJpaRepositories

@SpringBootApplication
@EntityScan(basePackageClasses = [TicketReservationEntity::class])
@EnableJpaRepositories(basePackageClasses = [TicketReservationRepository::class])
class TicketingApplication

fun main(args: Array<String>) {
	runApplication<TicketingApplication>(*args)
}
