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

package se.sbab.eventsourcing.repository

/**
 * Naming of the sequences of event ids in the SEQUENCES table. Each partition has its own sequence, named
 * EVENTID_[partitionId], so that transactions that write to different partitions lock different rows.
 */
object EventIdSequence {
    private const val PREFIX = "EVENTID_"

    fun nameOf(partitionId: Int) = "$PREFIX$partitionId"

    fun isEventIdSequence(name: String) = name.removePrefix(PREFIX).let { it != name && it.toIntOrNull() != null }
}
