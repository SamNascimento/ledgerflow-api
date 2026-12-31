package io.github.samnascimento.ledgerflow.accounts;

import static io.github.samnascimento.ledgerflow.shared.SupportedCurrency.BRL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Currency;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AccountTest {

    @Test
    void newAccountsStartActiveWithZeroBalance() {
        Account customer = Account.openCustomer(BRL);
        Account clearing = Account.openClearing(BRL);

        assertThat(customer.getType()).isEqualTo(AccountType.CUSTOMER);
        assertThat(clearing.getType()).isEqualTo(AccountType.CLEARING);
        assertThat(customer.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(customer.getBalanceCents()).isZero();
        assertThat(clearing.getBalanceCents()).isZero();
    }

    @Test
    void creditIncreasesAndDebitDecreasesBalance() {
        Account account = Account.openCustomer(BRL);

        account.credit(10_000);
        account.debit(10_000);

        assertThat(account.getBalanceCents()).isZero();
    }

    @Test
    void customerBalanceCannotBecomeNegative() {
        Account account = Account.openCustomer(BRL);
        account.credit(100);

        assertThatThrownBy(() -> account.debit(101))
                .isInstanceOf(InsufficientBalanceException.class);
        assertThat(account.getBalanceCents()).isEqualTo(100);
    }

    @Test
    void clearingBalanceMayBecomeNegative() {
        Account account = Account.openClearing(BRL);

        account.debit(10_000);

        assertThat(account.getBalanceCents()).isEqualTo(-10_000);
    }

    @Test
    void blockedAccountRefusesDebitAndCreditKeepingBalance() {
        Account account = Account.openCustomer(BRL);
        account.credit(100);
        account.block();

        assertThatThrownBy(() -> account.credit(50)).isInstanceOf(AccountBlockedException.class);
        assertThatThrownBy(() -> account.debit(50)).isInstanceOf(AccountBlockedException.class);
        assertThat(account.getBalanceCents()).isEqualTo(100);
    }

    @Test
    void blockingAndActivatingTwiceHaveNoFurtherEffect() {
        Account account = Account.openCustomer(BRL);

        account.block();
        account.block();
        assertThat(account.getStatus()).isEqualTo(AccountStatus.BLOCKED);

        account.activate();
        account.activate();
        assertThat(account.getStatus()).isEqualTo(AccountStatus.ACTIVE);
    }

    @Test
    void reactivatedAccountAcceptsMovementsAgain() {
        Account account = Account.openCustomer(BRL);
        account.block();
        account.activate();

        account.credit(100);
        account.debit(40);

        assertThat(account.getBalanceCents()).isEqualTo(60);
    }

    @Test
    void clearingAccountCannotBeBlocked() {
        Account account = Account.openClearing(BRL);

        assertThatThrownBy(account::block)
                .isInstanceOf(InvalidAccountOperationException.class);
        assertThat(account.getStatus()).isEqualTo(AccountStatus.ACTIVE);
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1, Long.MIN_VALUE})
    void nonPositiveAmountsAreRejected(long amount) {
        Account account = Account.openCustomer(BRL);

        assertThatThrownBy(() -> account.credit(amount))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> account.debit(amount))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(account.getBalanceCents()).isZero();
    }

    @Test
    void currencyOtherThanBrlIsRejected() {
        Currency usd = Currency.getInstance("USD");

        assertThatThrownBy(() -> Account.openCustomer(usd))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Account.openClearing(usd))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void balanceOverflowFailsInsteadOfWrappingAround() {
        Account account = Account.openCustomer(BRL);
        account.credit(Long.MAX_VALUE);

        assertThatThrownBy(() -> account.credit(1)).isInstanceOf(ArithmeticException.class);
        assertThat(account.getBalanceCents()).isEqualTo(Long.MAX_VALUE);
    }
}
