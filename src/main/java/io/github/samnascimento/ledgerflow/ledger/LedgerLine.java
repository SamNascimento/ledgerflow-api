package io.github.samnascimento.ledgerflow.ledger;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.Currency;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/** Débito ou crédito de um lançamento. Imutável: correções são feitas com um estorno. */
@Entity
@Immutable
@Table(name = "ledger_lines")
public class LedgerLine {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /**
     * Atribuído pelo banco no {@code INSERT}; define a ordem das linhas de uma conta. Só é
     * preenchido quando a linha é carregada: o Hibernate não consegue ler valores gerados de uma
     * entidade {@code @Immutable} logo após gravá-la.
     */
    @Column(name = "line_sequence", insertable = false, updatable = false)
    private Long lineSequence;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "journal_entry_id", nullable = false, updatable = false)
    private JournalEntry journalEntry;

    // Só o ID, para o módulo ledger não depender de accounts; a chave estrangeira garante que existe.
    @Column(name = "account_id", nullable = false, updatable = false)
    private UUID accountId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private LedgerDirection direction;

    @Column(name = "amount_cents", nullable = false, updatable = false)
    private long amountCents;

    @Column(nullable = false, updatable = false)
    private Currency currency;

    @Column(name = "balance_after_cents", nullable = false, updatable = false)
    private long balanceAfterCents;

    protected LedgerLine() {
    }

    private LedgerLine(UUID accountId, LedgerDirection direction, long amountCents,
            Currency currency, long balanceAfterCents) {
        if (amountCents <= 0) {
            throw new IllegalArgumentException("Amount must be positive: " + amountCents);
        }
        this.accountId = Objects.requireNonNull(accountId, "accountId");
        this.direction = direction;
        this.amountCents = amountCents;
        // A moeda é validada no lançamento, que precisa distinguir mistura de moeda não suportada.
        this.currency = Objects.requireNonNull(currency, "currency");
        this.balanceAfterCents = balanceAfterCents;
    }

    public static LedgerLine debit(UUID accountId, long amountCents, Currency currency,
            long balanceAfterCents) {
        return new LedgerLine(accountId, LedgerDirection.DEBIT, amountCents, currency,
                balanceAfterCents);
    }

    public static LedgerLine credit(UUID accountId, long amountCents, Currency currency,
            long balanceAfterCents) {
        return new LedgerLine(accountId, LedgerDirection.CREDIT, amountCents, currency,
                balanceAfterCents);
    }

    /** Uma linha pertence a um único lançamento, definido uma única vez. */
    void attachTo(JournalEntry entry) {
        if (journalEntry != null) {
            throw new IllegalStateException("Ledger line already belongs to a journal entry");
        }
        journalEntry = entry;
    }

    boolean isAttached() {
        return journalEntry != null;
    }

    public UUID getId() {
        return id;
    }

    public Long getLineSequence() {
        return lineSequence;
    }

    public JournalEntry getJournalEntry() {
        return journalEntry;
    }

    public UUID getAccountId() {
        return accountId;
    }

    public LedgerDirection getDirection() {
        return direction;
    }

    public long getAmountCents() {
        return amountCents;
    }

    public Currency getCurrency() {
        return currency;
    }

    public long getBalanceAfterCents() {
        return balanceAfterCents;
    }
}
