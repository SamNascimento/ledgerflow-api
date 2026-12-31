package io.github.samnascimento.ledgerflow.shared;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Erros que não são de um módulo específico. A classe base reconhece as exceções do Spring MVC;
 * aqui o corpo delas é trocado, porque os textos padrão são em inglês.
 */
@RestControllerAdvice
@Order(Ordered.LOWEST_PRECEDENCE)
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status,
            WebRequest request) {
        // As mensagens vêm das anotações de validação, que já são escritas em português.
        String detail = ex.getBindingResult().getAllErrors().getFirst().getDefaultMessage();
        return handleExceptionInternal(ex, ApiProblem.of(status, "INVALID_REQUEST", detail),
                headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException ex, HttpHeaders headers, HttpStatusCode status,
            WebRequest request) {
        ProblemDetail problem = ApiProblem.of(status, "INVALID_REQUEST",
                "Corpo da requisição ausente ou inválido");
        return handleExceptionInternal(ex, problem, headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        // As falhas que o próprio Spring MVC reconhece não chegam a unexpected(), e a classe base
        // não as registra.
        if (status.is5xxServerError()) {
            LOG.error("Server error while handling request", ex);
        }
        ProblemDetail problem = hasCode(body) ? (ProblemDetail) body : defaultProblem(status);
        return super.handleExceptionInternal(ex, problem, headers, status, request);
    }

    /** O detalhe da falha vai só para o log, para não expor nada interno na resposta. */
    @ExceptionHandler(Exception.class)
    ProblemDetail unexpected(Exception ex) {
        LOG.error("Unexpected error while handling request", ex);
        return defaultProblem(HttpStatus.INTERNAL_SERVER_ERROR);
    }

    private static boolean hasCode(Object body) {
        return body instanceof ProblemDetail problem && problem.getProperties() != null
                && problem.getProperties().containsKey("code");
    }

    private static ProblemDetail defaultProblem(HttpStatusCode status) {
        return switch (HttpStatus.valueOf(status.value())) {
            case NOT_FOUND -> ApiProblem.of(status, "RESOURCE_NOT_FOUND",
                    "Recurso não encontrado");
            case METHOD_NOT_ALLOWED -> ApiProblem.of(status, "METHOD_NOT_ALLOWED",
                    "Método não permitido para este recurso");
            case NOT_ACCEPTABLE -> ApiProblem.of(status, "NOT_ACCEPTABLE",
                    "Formato de resposta não suportado");
            case UNSUPPORTED_MEDIA_TYPE -> ApiProblem.of(status, "UNSUPPORTED_MEDIA_TYPE",
                    "O corpo deve ser enviado como application/json");
            default -> status.is5xxServerError()
                    ? ApiProblem.of(status, "INTERNAL_ERROR", "Erro interno no servidor")
                    : ApiProblem.of(status, "INVALID_REQUEST", "Requisição inválida");
        };
    }
}
