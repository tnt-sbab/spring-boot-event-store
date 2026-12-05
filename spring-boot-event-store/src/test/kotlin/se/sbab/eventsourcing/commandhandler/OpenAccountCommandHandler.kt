package se.sbab.eventsourcing.commandhandler

import se.sbab.event.AccountOpenedEvent
import se.sbab.eventsourcing.Event
import se.sbab.eventsourcing.command.OpenAccountCommand
import se.sbab.eventsourcing.domain.Account
import java.time.Instant
import java.util.function.Supplier

class OpenAccountCommandHandler(
    private val accountState: Account?,
    private val nowSupplier: Supplier<Instant> = Supplier { Instant.now() },
) {
    fun handle(command: OpenAccountCommand): Event {
        check(accountState == null) { "Account ${command.accountId} already opened" }
        return AccountOpenedEvent(nowSupplier.get(), command.accountId)
    }
}
