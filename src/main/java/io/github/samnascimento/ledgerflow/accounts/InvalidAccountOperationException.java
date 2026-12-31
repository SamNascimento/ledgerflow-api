package io.github.samnascimento.ledgerflow.accounts;

public class InvalidAccountOperationException extends RuntimeException {

    InvalidAccountOperationException(String message) {
        super(message);
    }
}
