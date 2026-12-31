package io.github.samnascimento.ledgerflow.accounts;

import io.github.samnascimento.ledgerflow.shared.ApiProblem;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.Currency;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestController
@RequestMapping("/api/v1/accounts")
public class AccountController {

    private final AccountService accounts;

    AccountController(AccountService accounts) {
        this.accounts = accounts;
    }

    @PostMapping
    ResponseEntity<AccountResponse> open(@Valid @RequestBody OpenAccountRequest request) {
        Account account = accounts.openCustomer(Currency.getInstance(request.currency()));
        return ResponseEntity.created(URI.create("/api/v1/accounts/" + account.getId()))
                .body(AccountResponse.from(account));
    }

    @GetMapping("/{accountId}")
    AccountResponse get(@PathVariable UUID accountId) {
        return AccountResponse.from(accounts.get(accountId));
    }

    @PatchMapping("/{accountId}/block")
    AccountResponse block(@PathVariable UUID accountId) {
        return AccountResponse.from(accounts.block(accountId));
    }

    @PatchMapping("/{accountId}/activate")
    AccountResponse activate(@PathVariable UUID accountId) {
        return AccountResponse.from(accounts.activate(accountId));
    }

    // Local ao controller: o único parâmetro convertido aqui é o ID da conta.
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ProblemDetail invalidAccountId() {
        return ApiProblem.of(HttpStatus.BAD_REQUEST, "INVALID_REQUEST",
                "O ID da conta deve ser um UUID válido");
    }
}
