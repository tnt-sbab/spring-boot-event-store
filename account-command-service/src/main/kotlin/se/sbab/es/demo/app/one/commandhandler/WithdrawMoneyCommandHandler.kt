package se.sbab.es.demo.app.one.commandhandler

import se.sbab.es.demo.app.one.aggregate.Account
import se.sbab.es.demo.app.one.command.WithdrawMoneyCommand
import se.sbab.event.MoneyWithdrawnEvent
import java.time.Instant
import java.util.function.Supplier

class WithdrawMoneyCommandHandler(
    private val account: Account?,
    private val nowSupplier: Supplier<Instant> = Supplier { Instant.now() }
) {
    fun handle(command: WithdrawMoneyCommand): MoneyWithdrawnEvent {
        checkNotNull(account) { "Account not found" }
        require(command.withdrawAmount > 0) { "Amount to withdraw cannot be zero or negative" }
        check(account.balance >= command.withdrawAmount) { "Insufficient account balance" }
        return MoneyWithdrawnEvent(nowSupplier.get(), command.accountId, command.withdrawAmount)
    }
}
