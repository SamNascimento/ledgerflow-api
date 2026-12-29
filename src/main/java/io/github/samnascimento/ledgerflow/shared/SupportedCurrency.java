package io.github.samnascimento.ledgerflow.shared;

import java.util.Currency;

/** Moeda aceita nesta fase. O PostgreSQL repete a regra com constraints {@code CHECK}. */
public final class SupportedCurrency {

    public static final Currency BRL = Currency.getInstance("BRL");

    private SupportedCurrency() {
    }

    public static Currency require(Currency currency) {
        if (!BRL.equals(currency)) {
            throw new IllegalArgumentException("Unsupported currency: " + currency);
        }
        return currency;
    }
}
