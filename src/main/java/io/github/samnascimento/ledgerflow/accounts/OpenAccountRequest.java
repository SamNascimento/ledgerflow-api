package io.github.samnascimento.ledgerflow.accounts;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** A moeda chega como texto para o erro ser o mesmo em código inexistente ou não suportado. */
public record OpenAccountRequest(
        @NotNull(message = OpenAccountRequest.CURRENCY_MESSAGE)
        @Pattern(regexp = "BRL", message = OpenAccountRequest.CURRENCY_MESSAGE)
        String currency) {

    static final String CURRENCY_MESSAGE = "A moeda deve ser BRL";
}
