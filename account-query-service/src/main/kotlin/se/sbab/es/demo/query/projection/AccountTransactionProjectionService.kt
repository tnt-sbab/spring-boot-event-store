package se.sbab.es.demo.query.projection

import org.springframework.context.event.EventListener
import org.springframework.stereotype.Service
import se.sbab.es.demo.query.repository.AccountTransaction
import se.sbab.es.demo.query.repository.AccountTransactionRepository
import se.sbab.event.MoneyDepositedEvent
import se.sbab.event.MoneyWithdrawnEvent

@Service
class AccountTransactionProjectionService(private val accountTransactionRepository: AccountTransactionRepository) {
    @EventListener
    fun on(event: MoneyDepositedEvent) =
        accountTransactionRepository.save(AccountTransaction(
            accountId = event.accountId,
            occurredAt = event.createdAt,
            amount = event.amount))

    @EventListener
    fun on(event: MoneyWithdrawnEvent) {
        accountTransactionRepository.save(AccountTransaction(
            accountId = event.accountId,
            occurredAt = event.createdAt,
            amount = - event.amount))
    }
}
