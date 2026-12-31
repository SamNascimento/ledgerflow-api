package io.github.samnascimento.ledgerflow.accounts;

import io.github.samnascimento.ledgerflow.shared.ApiProblem;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Vale para todos os controllers, porque depósito e transferência também vão lançar essas
 * exceções. Precisa vir antes do tratamento geral, que captura qualquer {@code Exception}.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
class AccountExceptionHandler {

    @ExceptionHandler(AccountNotFoundException.class)
    ProblemDetail accountNotFound() {
        return ApiProblem.of(HttpStatus.NOT_FOUND, "ACCOUNT_NOT_FOUND", "Conta não encontrada");
    }

    @ExceptionHandler(AccountBlockedException.class)
    ProblemDetail accountBlocked() {
        return ApiProblem.of(HttpStatus.UNPROCESSABLE_CONTENT, "ACCOUNT_BLOCKED",
                "Uma ou mais contas envolvidas estão bloqueadas");
    }

    // Hoje a única operação inválida é bloquear a conta interna.
    @ExceptionHandler(InvalidAccountOperationException.class)
    ProblemDetail invalidOperation() {
        return ApiProblem.of(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_OPERATION",
                "A conta interna não pode ser bloqueada");
    }
}
