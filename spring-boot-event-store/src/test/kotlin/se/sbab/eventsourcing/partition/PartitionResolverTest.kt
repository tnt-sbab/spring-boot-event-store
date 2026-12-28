package se.sbab.eventsourcing.partition

import org.apache.kafka.clients.producer.internals.BuiltInPartitioner
import org.apache.kafka.common.utils.Utils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import se.sbab.eventsourcing.EventStoreProperties
import java.util.UUID

class PartitionResolverTest {
    @Test
    fun `partition should be the same as the partition Kafka selects for the aggregate id as record key`() {
        for (numberOfPartitions in listOf(1, 2, 3, 4, 7, 12, 32, 100)) {
            val resolver = PartitionResolver(EventStoreProperties(numberOfPartitions))
            repeat(1000) {
                val aggregateId = UUID.randomUUID()
                val key = aggregateId.toString().toByteArray(Charsets.UTF_8) // What the Kafka StringSerializer does
                val kafkaPartition = Utils.toPositive(Utils.murmur2(key)) % numberOfPartitions
                assertEquals(kafkaPartition, resolver.partitionFor(aggregateId))
                assertEquals(BuiltInPartitioner.partitionForKey(key, numberOfPartitions), resolver.partitionFor(aggregateId))
            }
        }
    }

    @Test
    fun `partition of known aggregate ids should never change`() {
        // Pinned values, since changing the partition of an existing aggregate breaks the event store
        val sixteen = PartitionResolver(EventStoreProperties(16))
        assertEquals(10, sixteen.partitionFor(UUID.fromString("6f2d1b0e-3c1a-4a43-9d4e-0c7a3b8f5e21")))
        assertEquals(13, sixteen.partitionFor(UUID.fromString("00000000-0000-0000-0000-000000000000")))
        assertEquals(2, sixteen.partitionFor(UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff")))
        assertEquals(8, sixteen.partitionFor(UUID.fromString("123e4567-e89b-12d3-a456-426614174000")))
        val three = PartitionResolver(EventStoreProperties(3))
        assertEquals(2, three.partitionFor(UUID.fromString("6f2d1b0e-3c1a-4a43-9d4e-0c7a3b8f5e21")))
        assertEquals(0, three.partitionFor(UUID.fromString("00000000-0000-0000-0000-000000000000")))
    }

    @Test
    fun `one partition should always result in partition 0`() {
        val resolver = PartitionResolver(EventStoreProperties())
        repeat(100) { assertEquals(0, resolver.partitionFor(UUID.randomUUID())) }
    }

    @Test
    fun `aggregates should be spread over all partitions`() {
        val resolver = PartitionResolver(EventStoreProperties(8))
        val partitions = List(2000) { resolver.partitionFor(UUID.randomUUID()) }.groupingBy { it }.eachCount()
        assertEquals((0..7).toSet(), partitions.keys)
        assertTrue(partitions.values.all { it in 150..350 }, "Unbalanced partitions: $partitions")
    }

    @Test
    fun `number of partitions must be at least one`() {
        assertThrows<IllegalArgumentException> { EventStoreProperties(0) }
    }
}
