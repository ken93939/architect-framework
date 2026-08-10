package com.kenkwok.architect.starter.messaging

import org.apache.avro.Schema
import org.apache.avro.SchemaCompatibility

object AvroContractCompatibility {
	/** Candidate is the reader and current is the writer for backward compatibility. */
	fun requireBackwardCompatible(
		current: Schema,
		candidate: Schema,
	) {
		val result = SchemaCompatibility.checkReaderWriterCompatibility(candidate, current)
		require(result.type == SchemaCompatibility.SchemaCompatibilityType.COMPATIBLE) {
			"Incompatible Avro contract: ${result.description}"
		}
	}
}
