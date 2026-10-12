package com.kenkwok.architect.starter.configuration

import org.apache.kafka.clients.consumer.Consumer
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.apache.kafka.clients.producer.ProducerRecord
import org.apache.kafka.clients.producer.RecordMetadata
import org.apache.kafka.common.TopicPartition
import org.mockito.ArgumentMatchers
import org.mockito.Mockito
import org.springframework.kafka.core.KafkaTemplate
import org.springframework.kafka.listener.MessageListenerContainer
import org.springframework.kafka.support.SendResult
import java.time.Duration
import java.util.concurrent.CompletableFuture
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KafkaRecoveryTests {
	@Test
	fun `failed quarantine send does not complete source record recovery`() {
		assertFalse(recover(CompletableFuture.failedFuture(IllegalStateException("Kafka unavailable"))))
	}

	@Test
	fun `acknowledged quarantine send completes source record recovery`() {
		val result =
			SendResult(
				ProducerRecord("source-quarantine", "key", byteArrayOf(1)),
				RecordMetadata(TopicPartition("source-quarantine", 0), 0, 0, 0, 0, 1),
			)
		assertTrue(recover(CompletableFuture.completedFuture(result)))
	}

	@Suppress("UNCHECKED_CAST")
	private fun recover(send: CompletableFuture<SendResult<String, ByteArray>>): Boolean {
		val kafka = Mockito.mock(KafkaTemplate::class.java) as KafkaTemplate<String, ByteArray>
		Mockito.doReturn(send).`when`(kafka).send(ArgumentMatchers.any<ProducerRecord<String, ByteArray>>())
		val properties = ArchitectProperties(consumer = ArchitectProperties.Consumer(retryInterval = Duration.ofMillis(1), maxRetries = 0))
		val handler = ArchitectReliabilityAutoConfiguration().reliableKafkaErrorHandler(kafka, properties)
		val consumer = Mockito.mock(Consumer::class.java) as Consumer<String, ByteArray>
		val container = Mockito.mock(MessageListenerContainer::class.java)
		return handler.handleOne(
			IllegalStateException("Poison event"),
			ConsumerRecord("source", 0, 0, "key", byteArrayOf(1)),
			consumer,
			container,
		)
	}
}
