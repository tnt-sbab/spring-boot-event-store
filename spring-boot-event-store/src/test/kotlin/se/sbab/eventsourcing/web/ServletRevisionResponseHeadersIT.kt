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
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.context.WebApplicationContext
import se.sbab.demo.es.AccountId
import se.sbab.eventsourcing.command.DepositMoneyCommand
import se.sbab.eventsourcing.command.OpenAccountCommand
import se.sbab.eventsourcing.commandhandler.DepositMoneyCommandHandler
import se.sbab.eventsourcing.commandhandler.OpenAccountCommandHandler
import se.sbab.eventsourcing.domain.Account
import se.sbab.eventsourcing.service.CommandService
import java.util.UUID

@SpringBootTest(
    properties = [
        "spring.kafka.properties.schema.registry.url=mock://localhost:8081",
        "spring.kafka.properties.auto.register.schemas=true",
        "event-store.payload-topic=account-events",
    ],
)
class ServletRevisionResponseHeadersIT {
    @RestController
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    class AccountController(private val commandService: CommandService<Account>) {
        @PostMapping("/accounts/{id}/open")
        fun open(@PathVariable id: UUID) {
            val accountId = AccountId(id)
            commandService.apply(accountId) { OpenAccountCommandHandler(it).handle(OpenAccountCommand(accountId)) }
        }

        @PostMapping("/accounts/{id}/deposit")
        fun deposit(@PathVariable id: UUID) {
            val accountId = AccountId(id)
            commandService.apply(accountId) { DepositMoneyCommandHandler(it).handle(DepositMoneyCommand(accountId, 100)) }
        }
    }

    @Autowired
    lateinit var context: WebApplicationContext

    lateinit var mockMvc: MockMvc

    @BeforeEach
    fun init() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build()
    }

    @Test
    fun `Response should contain the aggregate id and the revision of the saved events`() {
        val id = UUID.randomUUID()
        mockMvc.perform(post("/accounts/$id/open"))
            .andExpect(status().isOk)
            .andExpect(header().string("aggregate-id", id.toString()))
            .andExpect(header().string("revision", "1"))
        mockMvc.perform(post("/accounts/$id/deposit"))
            .andExpect(status().isOk)
            .andExpect(header().string("aggregate-id", id.toString()))
            .andExpect(header().string("revision", "2"))
    }
}
