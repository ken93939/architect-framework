package com.kenkwok.architect.core.saga

import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ChoreographedSagaTests {
	private enum class State { STARTED, COMPLETED }

	private class Completed

	@Test
	fun `builds a typed saga definition`() {
		val definition =
			choreographedSaga("test", State.STARTED) {
				on<Completed>(State.STARTED, State.COMPLETED)
			}

		assertEquals("test", definition.name)
		assertEquals(State.STARTED, definition.initialState)
		assertEquals(State.COMPLETED, definition.transitions.single().to)
	}

	@Test
	fun `rejects duplicate transitions from the same state`() {
		assertFailsWith<IllegalArgumentException> {
			choreographedSaga("test", State.STARTED) {
				on<Completed>(State.STARTED, State.COMPLETED)
				on<Completed>(State.STARTED, State.COMPLETED)
			}
		}
	}

	@Test
	fun `rejects duplicate deadlines for one state`() {
		assertFailsWith<IllegalArgumentException> {
			choreographedSaga("test", State.STARTED) {
				on<Completed>(State.STARTED, State.COMPLETED)
				deadline(State.COMPLETED, Duration.ofMinutes(1)) { }
				deadline(State.COMPLETED, Duration.ofMinutes(2)) { }
			}
		}
	}

	@Test
	fun `rejects blank saga names`() {
		assertFailsWith<IllegalArgumentException> {
			choreographedSaga(" ", State.STARTED) {
				on<Completed>(State.STARTED, State.COMPLETED)
			}
		}
	}
}
