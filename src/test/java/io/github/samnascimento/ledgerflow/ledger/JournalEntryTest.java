package io.github.samnascimento.ledgerflow.ledger;

import static io.github.samnascimento.ledgerflow.shared.SupportedCurrency.BRL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Currency;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class JournalEntryTest {

    private static final Currency USD = Currency.getInstance("USD");

    @Test
    void balancedEntryIsAccepted() {
        JournalEntry entry = JournalEntry.post(List.of(debit(10_000, BRL), credit(10_000, BRL)));

        assertThat(entry.getLines()).hasSize(2)
                .allSatisfy(line -> assertThat(line.getJournalEntry()).isSameAs(entry));
    }

    @Test
    void balancedEntryMayHaveMoreThanTwoLines() {
        JournalEntry entry = JournalEntry.post(
                List.of(debit(300, BRL), credit(100, BRL), credit(200, BRL)));

        assertThat(entry.getLines()).hasSize(3);
    }

    @Test
    void entryWithoutLinesOrWithOneLineIsRejected() {
        assertThatThrownBy(() -> JournalEntry.post(List.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at least two lines");
        assertThatThrownBy(() -> JournalEntry.post(List.of(debit(100, BRL))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at least two lines");
    }

    @Test
    void unbalancedEntryIsRejected() {
        assertThatThrownBy(() -> JournalEntry.post(List.of(debit(100, BRL), credit(99, BRL))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unbalanced");
    }

    @Test
    void mixedCurrenciesAreRejected() {
        assertThatThrownBy(() -> JournalEntry.post(List.of(debit(100, BRL), credit(100, USD))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("mix currencies");
    }

    @Test
    void singleUnsupportedCurrencyIsRejected() {
        assertThatThrownBy(() -> JournalEntry.post(List.of(debit(100, USD), credit(100, USD))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported currency");
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1})
    void nonPositiveLineAmountIsRejected(long amount) {
        assertThatThrownBy(() -> debit(amount, BRL)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> credit(amount, BRL)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void totalOverflowFailsInsteadOfWrappingAround() {
        List<LedgerLine> lines = List.of(
                debit(Long.MAX_VALUE, BRL), debit(1, BRL), credit(1, BRL));

        assertThatThrownBy(() -> JournalEntry.post(lines)).isInstanceOf(ArithmeticException.class);
    }

    @Test
    void linesCannotBeReused() {
        LedgerLine debit = debit(100, BRL);
        LedgerLine credit = credit(100, BRL);

        assertThatThrownBy(() -> JournalEntry.post(List.of(debit, debit, credit, credit)))
                .isInstanceOf(IllegalArgumentException.class);

        JournalEntry.post(List.of(debit, credit));

        assertThatThrownBy(() -> JournalEntry.post(List.of(debit, credit)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void linesCannotBeChangedThroughTheEntry() {
        JournalEntry entry = JournalEntry.post(List.of(debit(100, BRL), credit(100, BRL)));

        assertThatThrownBy(() -> entry.getLines().add(debit(1, BRL)))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    private static LedgerLine debit(long amount, Currency currency) {
        return LedgerLine.debit(UUID.randomUUID(), amount, currency, 0);
    }

    private static LedgerLine credit(long amount, Currency currency) {
        return LedgerLine.credit(UUID.randomUUID(), amount, currency, 0);
    }
}
