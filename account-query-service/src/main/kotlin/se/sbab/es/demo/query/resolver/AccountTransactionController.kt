package se.sbab.es.demo.query.resolver

import org.springframework.graphql.data.method.annotation.BatchMapping
import org.springframework.graphql.data.method.annotation.SchemaMapping
import org.springframework.stereotype.Controller
import se.sbab.es.demo.query.repository.Account
import se.sbab.es.demo.query.repository.AccountTransaction
import se.sbab.es.demo.query.repository.AccountTransactionRepository
import java.time.OffsetDateTime
import java.time.ZoneOffset

@Controller
class AccountTransactionController(private val accountTransactionRepository: AccountTransactionRepository) {
    // Resolves Account.transactions for all accounts in the query with a single database query
    @BatchMapping(typeName = "Account", field = "transactions")
    fun transactions(accounts: List<Account>): Map<Account, List<AccountTransaction>> {
        val transactionsByAccountId = accountTransactionRepository
            .findByAccountIdIn(accounts.map { it.accountId })
            .groupBy { it.accountId }
        return accounts.associateWith { transactionsByAccountId[it.accountId] ?: emptyList() }
    }

    // The type is derived from the sign of the amount: negative is a withdrawal, otherwise a deposit
    @SchemaMapping(typeName = "Transaction", field = "transactionType")
    fun transactionType(transaction: AccountTransaction): TransactionType =
        if (transaction.amount < 0) TransactionType.WITHDRAWAL else TransactionType.DEPOSIT

    // The DateTime scalar does not accept Instant, so expose it as an OffsetDateTime in UTC
    @SchemaMapping(typeName = "Transaction", field = "occurredAt")
    fun occurredAt(transaction: AccountTransaction): OffsetDateTime =
        transaction.occurredAt.atOffset(ZoneOffset.UTC)
}
