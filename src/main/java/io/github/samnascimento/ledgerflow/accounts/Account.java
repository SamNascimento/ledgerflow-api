package io.github.samnascimento.ledgerflow.accounts;

import io.github.samnascimento.ledgerflow.shared.SupportedCurrency;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Currency;
import java.util.UUID;

/**
 * Conta com saldo materializado, em centavos. Para qualquer tipo de conta,
 * {@code saldo = créditos - débitos}, e a soma de todos os saldos do ledger é zero.
 */
@Entity
@Table(name = "accounts")
public class Account {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private AccountType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AccountStatus status;

    @Column(nullable = false, updatable = false)
    private Currency currency;

    @Column(name = "balance_cents", nullable = false)
    private long balanceCents;

    @Version
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Account() {
    }

    private Account(AccountType type, Currency currency) {
        this.type = type;
        this.status = AccountStatus.ACTIVE;
        this.currency = SupportedCurrency.require(currency);
        // O PostgreSQL guarda microssegundos; truncar evita que o valor mude ao ser recarregado.
        this.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public static Account openCustomer(Currency currency) {
        return new Account(AccountType.CUSTOMER, currency);
    }

    public static Account openClearing(Currency currency) {
        return new Account(AccountType.CLEARING, currency);
    }

    /**
     * Impede novos débitos e créditos. Repetir o bloqueio não muda nada.
     *
     * @throws InvalidAccountOperationException se for a conta de compensação, da qual todos os
     *         depósitos dependem
     */
    public void block() {
        if (type == AccountType.CLEARING) {
            throw new InvalidAccountOperationException(
                    "Clearing account cannot be blocked: " + id);
        }
        status = AccountStatus.BLOCKED;
    }

    public void activate() {
        status = AccountStatus.ACTIVE;
    }

    /**
     * Credita a conta.
     *
     * @throws AccountBlockedException se a conta estiver bloqueada
     */
    public void credit(long amountCents) {
        requirePositive(amountCents);
        requireActive();
        balanceCents = Math.addExact(balanceCents, amountCents);
    }

    /**
     * Debita a conta. Só a conta de compensação pode ficar negativa.
     *
     * @throws AccountBlockedException se a conta estiver bloqueada
     * @throws InsufficientBalanceException se uma conta de cliente ficaria negativa
     */
    public void debit(long amountCents) {
        requirePositive(amountCents);
        requireActive();
        long newBalance = Math.subtractExact(balanceCents, amountCents);
        if (type == AccountType.CUSTOMER && newBalance < 0) {
            throw new InsufficientBalanceException(id);
        }
        balanceCents = newBalance;
    }

    // A regra fica na entidade para valer em qualquer caso de uso que movimente saldo.
    private void requireActive() {
        if (status == AccountStatus.BLOCKED) {
            throw new AccountBlockedException(id);
        }
    }

    private static void requirePositive(long amountCents) {
        if (amountCents <= 0) {
            throw new IllegalArgumentException("Amount must be positive: " + amountCents);
        }
    }

    public UUID getId() {
        return id;
    }

    public AccountType getType() {
        return type;
    }

    public AccountStatus getStatus() {
        return status;
    }

    public Currency getCurrency() {
        return currency;
    }

    public long getBalanceCents() {
        return balanceCents;
    }

    public Long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
