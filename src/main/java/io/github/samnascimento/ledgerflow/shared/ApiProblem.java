package io.github.samnascimento.ledgerflow.shared;

import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;

/** Monta o corpo de erro da API: Problem Details com um {@code code} estável para o cliente. */
public final class ApiProblem {

    private ApiProblem() {
    }

    public static ProblemDetail of(HttpStatusCode status, String code, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(titleFor(status));
        problem.setProperty("code", code);
        return problem;
    }

    private static String titleFor(HttpStatusCode status) {
        return switch (HttpStatus.valueOf(status.value())) {
            case NOT_FOUND -> "Recurso não encontrado";
            case METHOD_NOT_ALLOWED -> "Método não permitido";
            case NOT_ACCEPTABLE -> "Formato de resposta não suportado";
            case UNSUPPORTED_MEDIA_TYPE -> "Tipo de conteúdo não suportado";
            case UNPROCESSABLE_CONTENT -> "Operação não permitida";
            default -> status.is5xxServerError() ? "Erro interno" : "Requisição inválida";
        };
    }
}
