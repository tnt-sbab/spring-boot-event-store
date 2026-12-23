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

package se.sbab.eventsourcing.snapshot

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

/**
 * Snapshots are stored in a Spring [org.springframework.cache.Cache], so the cache provider (local or distributed) is
 * selected with the standard `spring.cache.*` properties.
 *
 * @property enabled Enables snapshotting of aggregates annotated with [Snapshottable].
 * @property cacheName Name of the cache that holds the snapshots.
 * @property everyNRevisions Store a snapshot when at least this many events have been projected since the previous
 * snapshot (or since the first event). Zero disables this criterion.
 * @property projectionTimeThreshold Store a snapshot when reading and projecting the state took at least this long.
 * Zero disables this criterion.
 */
@ConfigurationProperties("event-store.snapshot")
data class SnapshotProperties(
    val enabled: Boolean = false,
    val cacheName: String = "event-store-snapshots",
    val everyNRevisions: Int = 100,
    val projectionTimeThreshold: Duration = Duration.ofMillis(200),
)
