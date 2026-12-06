package se.sbab.es.demo.query.resolver

import tools.jackson.databind.JsonNode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.graphql.test.autoconfigure.tester.AutoConfigureGraphQlTester
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.ApplicationEventPublisher
import org.springframework.graphql.test.tester.GraphQlTester
import org.springframework.transaction.annotation.Transactional
import se.sbab.demo.es.AccountId
import se.sbab.es.demo.query.repository.Account
import se.sbab.es.demo.query.repository.AccountRepository
import se.sbab.es.demo.query.repository.AccountTransaction
import se.sbab.es.demo.query.repository.AccountTransactionRepository
import se.sbab.event.AccountOpenedEvent
import se.sbab.event.MoneyDepositedEvent
import java.time.Instant

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@AutoConfigureGraphQlTester
class AccountControllerIT {
    @Autowired
    lateinit var graphQlTester: GraphQlTester

    @Autowired
    lateinit var applicationEventPublisher: ApplicationEventPublisher

    @Autowired
    lateinit var accountRepository: AccountRepository

    @Autowired
    lateinit var accountTransactionRepository: AccountTransactionRepository


    private val now = Instant.now()

    @BeforeEach
    @Transactional
    fun init() {
        accountTransactionRepository.deleteAll()
        accountRepository.deleteAll()
    }

    @Test
    fun `resolve a non existing account should return value null for data account and no errors`() {
        val accountId = AccountId()
        val response = findAccount(accountId)
        response.errors().verify().path("\$.data.account").valueIsNull()
    }

    @Test
    fun `resolve a new empty account should return correct account with zero balance`() {
        val accountId = AccountId()
        applicationEventPublisher.publishEvent(AccountOpenedEvent(now, accountId))
        val account = findAccount(accountId).getAccount()
        assertEquals(accountId, account.accountId)
        assertEquals(0, account.balance)
    }

    @Test
    fun `resolve an account with money deposited should return correct account with correct balance`() {
        val accountId = AccountId()
        val amount = 10500
        applicationEventPublisher.publishEvent(AccountOpenedEvent(now, accountId))
        applicationEventPublisher.publishEvent(MoneyDepositedEvent(now, accountId, amount))
        val account = findAccount(accountId).getAccount()
        assertEquals(accountId, account.accountId)
        assertEquals(amount, account.balance)
    }

    @Test
    fun `resolve all account in an empty repository should return an empty result`() {
        findAccounts(0, 10).getAccounts().apply {
            get("accounts").apply {
                assertTrue(isArray)
                assertEquals(0, size())
            }
            get("page").apply {
                assertEquals(0, get("number").intValue())
                assertEquals(0, get("totalPages").intValue())
                assertFalse(get("hasNext").booleanValue())
                assertFalse(get("hasPrevious").booleanValue())
            }
        }
    }

    @Test
    fun `resolve 10 accounts with a page size of 10 should return one page with 10 items`() {
        val balance = 1000
        createAccounts(10, balance)
        findAccounts(0, 10).getAccounts().apply() {
            get("accounts").apply {
                assertTrue(isArray)
                assertEquals(10, size())
                forEach { account -> assertEquals(balance, account.get("balance").intValue()) }
            }
            get("page").apply {
                assertEquals(0, get("number").intValue())
                assertEquals(1, get("totalPages").intValue())
                assertFalse(get("hasNext").booleanValue())
                assertFalse(get("hasPrevious").booleanValue())
            }
        }
    }

    @Test
    fun `resolve 15 accounts with a page size of 9 should return two pages with 9 and 6 items`() {
        val balance = 100
        createAccounts(15, balance)

        findAccounts(0, 9).getAccounts().apply() {
            get("accounts").apply {
                assertTrue(isArray)
                assertEquals(9, size())
                forEach { account -> assertEquals(balance, account.get("balance").intValue()) }
            }
            get("page").apply {
                assertEquals(0, get("number").intValue())
                assertEquals(2, get("totalPages").intValue())
                assertTrue(get("hasNext").booleanValue())
                assertFalse(get("hasPrevious").booleanValue())
            }
        }

        findAccounts(1, 9).getAccounts().apply() {
            get("accounts").apply {
                assertTrue(isArray)
                assertEquals(6, size())
                forEach { account -> assertEquals(balance, account.get("balance").intValue()) }
            }
            get("page").apply {
                assertEquals(1, get("number").intValue())
                assertEquals(2, get("totalPages").intValue())
                assertFalse(get("hasNext").booleanValue())
                assertTrue(get("hasPrevious").booleanValue())
            }
        }
    }

    @Test
    fun `resolve an account should return its transactions and no others`() {
        val accountId = AccountId()
        val otherAccountId = AccountId()
        applicationEventPublisher.publishEvent(AccountOpenedEvent(now, accountId))
        applicationEventPublisher.publishEvent(AccountOpenedEvent(now, otherAccountId))
        accountTransactionRepository.save(AccountTransaction(accountId = accountId, occurredAt = now, amount = 1000))
        accountTransactionRepository.save(AccountTransaction(accountId = accountId, occurredAt = now, amount = -400))
        accountTransactionRepository.save(AccountTransaction(accountId = otherAccountId, occurredAt = now, amount = 50))

        val transactions = graphQlTester.documentName("accountWithTransactions")
            .variable("accountId", accountId).execute()
            .errors().verify()
            .path("\$.data.account.transactions").entity(JsonNode::class.java).get()

        val amounts = (0 until transactions.size()).map { transactions.get(it).get("amount").asInt() }
        assertEquals(listOf(1000, -400), amounts.sortedDescending())
        val typesByAmount = (0 until transactions.size()).associate {
            transactions.get(it).get("amount").asInt() to transactions.get(it).get("transactionType").asString()
        }
        assertEquals(mapOf(1000 to "DEPOSIT", -400 to "WITHDRAWAL"), typesByAmount)
    }

    @Test
    fun `resolve an account without transactions should return an empty list`() {
        val accountId = AccountId()
        applicationEventPublisher.publishEvent(AccountOpenedEvent(now, accountId))

        graphQlTester.documentName("accountWithTransactions").variable("accountId", accountId).execute()
            .errors().verify()
            .path("\$.data.account.transactions").entityList(Any::class.java).hasSize(0)
    }

    private fun findAccount(accountId: AccountId): GraphQlTester.Response =
        graphQlTester.documentName("account").variable("accountId", accountId).execute()

    private fun findAccounts(page: Int, size: Int): GraphQlTester.Response =
        graphQlTester.documentName("accounts").variable("page", page).variable("size", size).execute()

    private fun GraphQlTester.Response.getAccount(): Account =
        errors().verify().path("\$.data.account").entity(Account::class.java).get()

    private fun GraphQlTester.Response.getAccounts(): JsonNode =
        errors().verify().path("\$.data.accounts").entity(JsonNode::class.java).get()

    private fun createAccounts(noOfAccounts: Int, balance: Int): List<AccountId> =
        (1..noOfAccounts).map { createAccount(balance) }

    private fun createAccount(balance: Int): AccountId {
        val accountId = AccountId()
        applicationEventPublisher.publishEvent(AccountOpenedEvent(now, accountId))
        applicationEventPublisher.publishEvent(MoneyDepositedEvent(now, accountId, balance))
        return accountId
    }
}
