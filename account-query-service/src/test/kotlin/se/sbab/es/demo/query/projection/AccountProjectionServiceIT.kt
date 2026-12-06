package se.sbab.es.demo.query.projection

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.ApplicationEventPublisher
import se.sbab.demo.es.AccountId
import se.sbab.es.demo.query.repository.AccountRepository
import se.sbab.es.demo.query.repository.AccountTransactionRepository
import se.sbab.event.AccountOpenedEvent
import se.sbab.event.MoneyDepositedEvent
import se.sbab.event.MoneyWithdrawnEvent
import java.time.Instant

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class AccountProjectionServiceIT {
    @Autowired
    lateinit var applicationEventPublisher: ApplicationEventPublisher

    @Autowired
    lateinit var accountRepository: AccountRepository

    @Autowired
    lateinit var accountTransactionRepository: AccountTransactionRepository

    private val now = Instant.now()

    @BeforeEach
    fun init() {
        accountTransactionRepository.deleteAll()
        accountRepository.deleteAll()
    }

    @Test
    fun `AccountOpenedEvent should add the account to accountRepository with balance zero`() {
        val accountId = AccountId()
        applicationEventPublisher.publishEvent(AccountOpenedEvent(now, accountId))
        val account = accountRepository.findByAccountId(accountId)!!
        assertEquals(accountId, account.accountId)
        assertEquals(0, account.balance)
    }

    @Test
    fun `MoneyDepositedEvent should add the amount to the balance`() {
        val accountId = AccountId()
        val amount = 1234
        applicationEventPublisher.publishEvent(AccountOpenedEvent(now, accountId))
        applicationEventPublisher.publishEvent(MoneyDepositedEvent(now, accountId, amount))
        val account = accountRepository.findByAccountId(accountId)!!
        assertEquals(accountId, account.accountId)
        assertEquals(amount, account.balance)
    }

    @Test
    fun `MoneyWithdrawnEvent should reduce the amount to the balance`() {
        val accountId = AccountId()
        val depositAmount = 5000
        val withdrawAmount = 1000
        applicationEventPublisher.publishEvent(AccountOpenedEvent(now, accountId))
        applicationEventPublisher.publishEvent(MoneyDepositedEvent(now, accountId, depositAmount))
        applicationEventPublisher.publishEvent(MoneyWithdrawnEvent(now, accountId, withdrawAmount))
        val account = accountRepository.findByAccountId(accountId)!!
        assertEquals(accountId, account.accountId)
        assertEquals(4000, account.balance)
    }

    @Test
    fun `MoneyDepositedEvent on a non existing account should throw an exception`() {
        val accountId = AccountId()
        val exception = assertThrows(IllegalStateException::class.java) {
            applicationEventPublisher.publishEvent(MoneyDepositedEvent(now, accountId, 5000))
        }
        assertEquals("Account with id=$accountId not found", exception.message)
    }

    @Test
    fun `MoneyWithdrawnEvent on a non existing account should throw an exception`() {
        val accountId = AccountId()
        val exception = assertThrows(IllegalStateException::class.java) {
            applicationEventPublisher.publishEvent(MoneyWithdrawnEvent(now, accountId, 5000))
        }
        assertEquals("Account with id=$accountId not found", exception.message)
    }
}
