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

package se.sbab.eventsourcing

import org.springframework.boot.context.properties.ConfigurationProperties

/**
 * @property partitions Number of partitions of the event store. Each partition has its own sequence of event ids, so
 * events of aggregates in different partitions can be written concurrently without waiting for each other.
 * The number is decided when the first event is stored. It can not be changed afterwards without a manual migration.
 */
@ConfigurationProperties("event-store")
data class EventStoreProperties(
    val partitions: Int = 1,
) {
    init {
        require(partitions >= 1) { "event-store.partitions must be at least 1, but was $partitions" }
    }
}
