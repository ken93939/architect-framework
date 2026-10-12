package com.kenkwok.architect.starter.configuration

import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertFailsWith

class ArchitectPropertiesTests {
	@Test
	fun `rejects a relay lease that cannot cover one publish timeout`() {
		assertFailsWith<IllegalArgumentException> {
			ArchitectProperties.Relay(
				leaseDuration = Duration.ofSeconds(10),
				publishTimeout = Duration.ofSeconds(10),
			)
		}
	}

	@Test
	fun `rejects nonpositive worker and retention settings`() {
		assertFailsWith<IllegalArgumentException> { ArchitectProperties.Relay(batchSize = 0) }
		assertFailsWith<IllegalArgumentException> { ArchitectProperties.ExternalOperations(maxAttempts = 0) }
		assertFailsWith<IllegalArgumentException> {
			ArchitectProperties.Maintenance(inboxRetention = Duration.ZERO)
		}
	}
}
