package se.sbab.es.demo.query.repository

import jakarta.persistence.AttributeOverride
import jakarta.persistence.Column
import jakarta.persistence.Embedded
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.SequenceGenerator
import se.sbab.demo.es.AccountId
import java.time.Instant

@Entity(name = "ACCOUNT_TRANSACTIONS")
data class AccountTransaction(
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "account_transactions_seq")
    @SequenceGenerator(
        name = "account_transactions_seq",
        sequenceName = "ACCOUNT_TRANSACTIONS_SEQ",
        allocationSize = 1
    )
    val id: Long? = null,

    @Column(nullable = false)
    val occurredAt: Instant,

    // Positive for deposits, negative for withdrawals
    @Column(nullable = false)
    val amount: Int,

    @Embedded
    @AttributeOverride(name = "id", column = Column(name = "ACCOUNT_ID", nullable = false))
    val accountId: AccountId,
)
