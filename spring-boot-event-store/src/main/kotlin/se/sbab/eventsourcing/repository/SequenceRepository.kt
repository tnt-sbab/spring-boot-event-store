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

import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.CrudRepository

interface SequenceRepository : CrudRepository<SequenceEntity, String> {
    /**
     * Locks the row of the sequence until the end of the transaction. Returns the number of updated rows, which is
     * zero if there is no sequence with the [name].
     */
    @Modifying
    @Query("update SEQUENCES set lastUsedSeqNum = lastUsedSeqNum + :numberOfSequenceValues where name = :name")
    fun incrementBy(name: String, numberOfSequenceValues: Long): Int

    @Query("select lastUsedSeqNum from SEQUENCES where name = :name")
    fun getLastUsedSeq(name: String): Long
}
