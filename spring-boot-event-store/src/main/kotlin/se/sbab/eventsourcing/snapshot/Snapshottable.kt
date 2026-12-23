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

/**
 * Marks a [se.sbab.eventsourcing.DomainState] class as eligible for snapshotting when
 * `event-store.snapshot.enabled=true`. The class is stored in the cache as JSON, so it must be (de)serializable by Jackson,
 * which is the case for Kotlin data classes out of the box.
 *
 * A signature is computed from the structure of the class (field names and types, recursively). A cached snapshot with a
 * different signature is ignored and the state is rebuilt from the events.
 *
 * @property version Increase if the meaning of the state changes without changing its structure, for example when the
 * logic in `onEvent` changes.
 * @property everyNRevisions Overrides `event-store.snapshot.every-n-revisions` for this class. [USE_DEFAULT] uses the
 * configured value and 0 disables this criterion.
 * @property projectionTimeThresholdMs Overrides `event-store.snapshot.projection-time-threshold` (in milliseconds) for
 * this class. [USE_DEFAULT] uses the configured value and 0 disables this criterion.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
@MustBeDocumented
annotation class Snapshottable(
    val version: Int = 1,
    val everyNRevisions: Int = USE_DEFAULT,
    val projectionTimeThresholdMs: Long = USE_DEFAULT_LONG,
) {
    companion object {
        const val USE_DEFAULT = -1
        const val USE_DEFAULT_LONG = -1L
    }
}
