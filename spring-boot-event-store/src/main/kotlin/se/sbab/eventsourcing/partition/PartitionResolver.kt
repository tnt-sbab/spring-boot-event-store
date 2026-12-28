/**
 * Copyright 2024 SBAB Bank AB
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package se.sbab.eventsourcing.partition

import org.springframework.stereotype.Component
import se.sbab.eventsourcing.EventStoreProperties
import java.util.UUID

/**
 * Decides which partition an aggregate belongs to.
 *
 * The partition is calculated exactly like the default partitioner of the Kafka producer does it for a record with the
 * aggregate id as key, serialized with the StringSerializer: the murmur2 hash of the UTF-8 bytes of the textual UUID,
 * made positive, modulo the number of partitions. With the same number of partitions in the event store and in the
 * Kafka topic, the events of an aggregate end up in the Kafka partition with the same number as the event store
 * partition.
 *
 * The result must never change for an existing aggregate, since the events of an aggregate are expected to be found
 * in one partition.
 */
@Component
class PartitionResolver(properties: EventStoreProperties) {
    val numberOfPartitions: Int = properties.partitions

    fun partitionFor(aggregateId: UUID): Int {
        val key = aggregateId.toString().toByteArray(Charsets.UTF_8)
        return (murmur2(key) and 0x7fffffff) % numberOfPartitions
    }
}

// Same as org.apache.kafka.common.utils.Utils.murmur2, which is not used here to keep the persisted partition ids
// independent of the Kafka client library.
private fun murmur2(data: ByteArray): Int {
    val m = 0x5bd1e995
    val r = 24
    val length = data.size
    var h = 0x9747b28c.toInt() xor length

    for (i in 0 until length / 4) {
        val i4 = i * 4
        var k = (data[i4].toInt() and 0xff) or
            ((data[i4 + 1].toInt() and 0xff) shl 8) or
            ((data[i4 + 2].toInt() and 0xff) shl 16) or
            ((data[i4 + 3].toInt() and 0xff) shl 24)
        k *= m
        k = k xor (k ushr r)
        k *= m
        h *= m
        h = h xor k
    }

    val tail = length and 3.inv()
    when (length % 4) {
        3 -> {
            h = h xor ((data[tail + 2].toInt() and 0xff) shl 16)
            h = h xor ((data[tail + 1].toInt() and 0xff) shl 8)
            h = h xor (data[tail].toInt() and 0xff)
            h *= m
        }

        2 -> {
            h = h xor ((data[tail + 1].toInt() and 0xff) shl 8)
            h = h xor (data[tail].toInt() and 0xff)
            h *= m
        }

        1 -> {
            h = h xor (data[tail].toInt() and 0xff)
            h *= m
        }
    }

    h = h xor (h ushr 13)
    h *= m
    h = h xor (h ushr 15)
    return h
}
