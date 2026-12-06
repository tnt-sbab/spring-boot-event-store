package se.sbab.es.demo.query.repository

import org.springframework.data.repository.CrudRepository
import se.sbab.demo.es.AccountId

interface AccountTransactionRepository : CrudRepository<AccountTransaction, Long> {
    fun findByAccountId(accountId: AccountId): List<AccountTransaction>
    fun findByAccountIdIn(accountIds: Collection<AccountId>): List<AccountTransaction>
}
