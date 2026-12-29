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

import io.micrometer.context.ContextRegistry
import io.micrometer.context.ThreadLocalAccessor
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.filter.reactive.ServerWebExchangeContextFilter
import org.springframework.web.server.ServerWebExchange
import reactor.core.publisher.Hooks
import se.sbab.eventsourcing.repository.Revision
import se.sbab.eventsourcing.web.RevisionResponseHeaders.Companion.AGGREGATE_ID_HEADER_NAME
import se.sbab.eventsourcing.web.RevisionResponseHeaders.Companion.REVISION_HEADER_NAME
import java.util.UUID

@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.REACTIVE)
class ReactiveRevisionResponseHeadersConfiguration {
    @Bean
    @ConditionalOnMissingBean
    fun serverWebExchangeContextFilter() = ServerWebExchangeContextFilter()

    @Bean
    fun reactiveRevisionResponseHeaders(): RevisionResponseHeaders = ReactiveRevisionResponseHeaders()
}

/**
 * WebFlux has no thread bound request like the Servlet API has, but saving events is blocking. The exchange is
 * therefore put in the Reactor context by [ServerWebExchangeContextFilter] and, with automatic context propagation,
 * made available to blocking code on the current thread by this [ThreadLocalAccessor].
 */
class ReactiveRevisionResponseHeaders : RevisionResponseHeaders, ThreadLocalAccessor<ServerWebExchange> {
    init {
        ContextRegistry.getInstance().registerThreadLocalAccessor(this)
        Hooks.enableAutomaticContextPropagation()
    }

    override fun add(aggregateId: UUID, revision: Revision) {
        current.get()?.response?.takeUnless { it.isCommitted }?.headers?.let { headers ->
            headers.set(AGGREGATE_ID_HEADER_NAME, aggregateId.toString())
            headers.set(REVISION_HEADER_NAME, revision.value.toString())
        }
    }

    override fun key(): Any = ServerWebExchangeContextFilter.EXCHANGE_CONTEXT_ATTRIBUTE

    override fun getValue(): ServerWebExchange? = current.get()

    override fun setValue(value: ServerWebExchange) = current.set(value)

    override fun setValue() = current.remove()

    private companion object {
        // Shared, so that every instance sees the exchange no matter which one is registered in the ContextRegistry
        val current = ThreadLocal<ServerWebExchange>()
    }
}
