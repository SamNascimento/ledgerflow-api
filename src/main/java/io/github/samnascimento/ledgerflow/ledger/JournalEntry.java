package io.github.samnascimento.ledgerflow.ledger;

import io.github.samnascimento.ledgerflow.shared.SupportedCurrency;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/**
 * Lançamento contábil de partidas dobradas. Nasce completo e balanceado; o PostgreSQL confere a
 * mesma regra no {@code COMMIT}, como última linha de defesa.
 */
@Entity
@Immutable
@Table(name = "journal_entries")
public class JournalEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** O PostgreSQL exige que o total gravado de linhas seja este, o que barra acréscimos. */
    @Column(name = "line_count", nullable = false, updatable = false)
    private int lineCount;

    @OneToMany(mappedBy = "journalEntry", cascade = CascadeType.PERSIST)
    @OrderBy("lineSequence")
    private List<LedgerLine> lines = new ArrayList<>();

    protected JournalEntry() {
    }

    private JournalEntry(List<LedgerLine> newLines) {
        // O PostgreSQL guarda microssegundos; truncar evita que o valor mude ao ser recarregado.
        this.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        this.lineCount = newLines.size();
        newLines.forEach(line -> {
            line.attachTo(this);
            lines.add(line);
        });
    }

    /**
     * Cria o lançamento a partir de todas as suas linhas.
     *
     * @throws IllegalArgumentException se houver menos de duas linhas, moedas misturadas ou não
     *         suportadas, ou total de débitos diferente do total de créditos
     * @throws ArithmeticException se o total de débitos ou de créditos exceder 64 bits
     */
    public static JournalEntry post(List<LedgerLine> lines) {
        List<LedgerLine> copy = List.copyOf(lines);
        requireTwoDistinctUnusedLines(copy);
        requireSingleSupportedCurrency(copy);
        requireBalanced(copy);
        return new JournalEntry(copy);
    }

    private static void requireTwoDistinctUnusedLines(List<LedgerLine> lines) {
        if (lines.size() < 2) {
            throw new IllegalArgumentException("Journal entry needs at least two lines");
        }
        // Validado antes de associar qualquer linha, para uma falha não deixar o conjunto pela metade.
        if (new HashSet<>(lines).size() != lines.size()
                || lines.stream().anyMatch(LedgerLine::isAttached)) {
            throw new IllegalArgumentException("Ledger lines cannot be reused");
        }
    }

    private static void requireSingleSupportedCurrency(List<LedgerLine> lines) {
        if (lines.stream().map(LedgerLine::getCurrency).distinct().count() > 1) {
            throw new IllegalArgumentException("Journal entry cannot mix currencies");
        }
        SupportedCurrency.require(lines.getFirst().getCurrency());
    }

    private static void requireBalanced(List<LedgerLine> lines) {
        long debits = total(lines, LedgerDirection.DEBIT);
        long credits = total(lines, LedgerDirection.CREDIT);
        if (debits != credits) {
            throw new IllegalArgumentException(
                    "Unbalanced journal entry: debits " + debits + ", credits " + credits);
        }
    }

    private static long total(List<LedgerLine> lines, LedgerDirection direction) {
        // addExact falha em caso de overflow, em vez de inverter o sinal do total.
        return lines.stream()
                .filter(line -> line.getDirection() == direction)
                .mapToLong(LedgerLine::getAmountCents)
                .reduce(0L, Math::addExact);
    }

    public UUID getId() {
        return id;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public List<LedgerLine> getLines() {
        return Collections.unmodifiableList(lines);
    }
}
