package se.sbab.es.demo.app.one.commandhandler

import se.sbab.es.demo.app.one.aggregate.Account
import se.sbab.es.demo.app.one.command.OpenAccountCommand
import se.sbab.event.AccountOpenedEvent
import java.time.Instant
import java.util.function.Supplier

class OpenAccountCommandHandler(
    private val account: Account?,
    private val nowSupplier: Supplier<Instant> = Supplier { Instant.now() }
) {
    fun handle(command: OpenAccountCommand): AccountOpenedEvent {
        check(account == null) { "Account is already opened" }
        return AccountOpenedEvent(nowSupplier.get(), command.accountId)
    }
}
