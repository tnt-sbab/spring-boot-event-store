package se.sbab.es.demo.query.repository

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import se.sbab.demo.es.AccountId
import java.time.Instant
import java.time.OffsetDateTime

@DataJpaTest
class AccountTransactionRepositoryIT {
    @Autowired
    lateinit var accountRepository: AccountRepository

    @Autowired
    lateinit var accountTransactionRepository: AccountTransactionRepository

    @BeforeEach
    fun init() {
        accountTransactionRepository.deleteAll()
        accountRepository.deleteAll()
    }

    @Test
    fun `find transactions by account id should return only that accounts transactions`() {
        val account = createAccount()
        val otherAccount = createAccount()
        val now = Instant.now()
        accountTransactionRepository.save(AccountTransaction(accountId = account.accountId, occurredAt = now, amount = 1000))
        accountTransactionRepository.save(AccountTransaction(accountId = account.accountId, occurredAt = now, amount = -400))
        accountTransactionRepository.save(AccountTransaction(accountId = otherAccount.accountId, occurredAt = now, amount = 50))

        val result = accountTransactionRepository.findByAccountId(account.accountId)

        assertEquals(listOf(1000, -400), result.map { it.amount }.sortedDescending())
        result.forEach { assertNotNull(it.id) }
    }

    private fun createAccount(): Account {
        val now = OffsetDateTime.now()
        return accountRepository.save(Account(AccountId(), now, now, 0))
    }
}
