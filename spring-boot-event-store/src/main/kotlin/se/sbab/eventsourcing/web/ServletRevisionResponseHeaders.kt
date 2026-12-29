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

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication
import org.springframework.stereotype.Component
import org.springframework.web.context.request.RequestContextHolder
import org.springframework.web.context.request.ServletRequestAttributes
import se.sbab.eventsourcing.repository.Revision
import se.sbab.eventsourcing.web.RevisionResponseHeaders.Companion.AGGREGATE_ID_HEADER_NAME
import se.sbab.eventsourcing.web.RevisionResponseHeaders.Companion.REVISION_HEADER_NAME
import java.util.UUID

@Component
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
class ServletRevisionResponseHeaders : RevisionResponseHeaders {
    override fun add(aggregateId: UUID, revision: Revision) {
        (RequestContextHolder.getRequestAttributes() as? ServletRequestAttributes)?.response?.let { response ->
            response.setHeader(AGGREGATE_ID_HEADER_NAME, aggregateId.toString())
            response.setIntHeader(REVISION_HEADER_NAME, revision.value)
        }
    }
}
