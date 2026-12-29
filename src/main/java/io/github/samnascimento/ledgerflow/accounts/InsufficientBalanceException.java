package io.github.samnascimento.ledgerflow.accounts;

import java.util.UUID;

public class InsufficientBalanceException extends RuntimeException {

    InsufficientBalanceException(UUID accountId) {
        super("Insufficient balance in account " + accountId);
    }
}
