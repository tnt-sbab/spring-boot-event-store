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

package se.sbab.eventsourcing.web

import se.sbab.eventsourcing.repository.Revision
import java.util.UUID

/**
 * Tells the caller of the current web request which aggregate was changed and to which [Revision], so that it can
 * wait for the read side to catch up. Works for both Servlet and WebFlux applications and is a no-op outside a request.
 */
interface RevisionResponseHeaders {
    fun add(aggregateId: UUID, revision: Revision)

    companion object {
        const val REVISION_HEADER_NAME = "revision"
        const val AGGREGATE_ID_HEADER_NAME = "aggregate-id"
    }
}
