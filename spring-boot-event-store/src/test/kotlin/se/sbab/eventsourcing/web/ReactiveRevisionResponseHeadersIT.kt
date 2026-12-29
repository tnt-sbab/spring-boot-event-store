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

import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.test.web.reactive.server.WebTestClient
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RestController
import reactor.core.publisher.Mono
import reactor.core.scheduler.Schedulers
import se.sbab.demo.es.AccountId
import se.sbab.eventsourcing.command.DepositMoneyCommand
import se.sbab.eventsourcing.command.OpenAccountCommand
import se.sbab.eventsourcing.commandhandler.DepositMoneyCommandHandler
import se.sbab.eventsourcing.commandhandler.OpenAccountCommandHandler
import se.sbab.eventsourcing.domain.Account
import se.sbab.eventsourcing.service.CommandService
import java.util.UUID

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "spring.main.web-application-type=reactive",
        "spring.kafka.properties.schema.registry.url=mock://localhost:8081",
        "spring.kafka.properties.auto.register.schemas=true",
        "event-store.payload-topic=account-events",
    ],
)
class ReactiveRevisionResponseHeadersIT {
    @RestController
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.REACTIVE)
    class AccountController(private val commandService: CommandService<Account>) {
        @PostMapping("/accounts/{id}/open")
        fun open(@PathVariable id: UUID) {
            val accountId = AccountId(id)
            commandService.apply(accountId) { OpenAccountCommandHandler(it).handle(OpenAccountCommand(accountId)) }
        }

        @PostMapping("/accounts/{id}/deposit")
        fun deposit(@PathVariable id: UUID): Mono<Void> = Mono.fromCallable {
            val accountId = AccountId(id)
            commandService.apply(accountId) { DepositMoneyCommandHandler(it).handle(DepositMoneyCommand(accountId, 100)) }
        }.subscribeOn(Schedulers.boundedElastic()).then()
    }

    @LocalServerPort
    var port: Int = 0

    lateinit var client: WebTestClient

    @BeforeEach
    fun init() {
        client = WebTestClient.bindToServer().baseUrl("http://localhost:$port").build()
    }

    @Test
    fun `Response should contain the aggregate id and the revision of the saved events`() {
        val id = UUID.randomUUID()
        client.post().uri("/accounts/$id/open").exchange()
            .expectStatus().isOk
            .expectHeader().valueEquals("aggregate-id", id.toString())
            .expectHeader().valueEquals("revision", "1")
    }

    @Test
    fun `Response should contain the headers when the command is handled on another thread`() {
        val id = UUID.randomUUID()
        client.post().uri("/accounts/$id/open").exchange().expectStatus().isOk
        client.post().uri("/accounts/$id/deposit").exchange()
            .expectStatus().isOk
            .expectHeader().valueEquals("aggregate-id", id.toString())
            .expectHeader().valueEquals("revision", "2")
    }
}
