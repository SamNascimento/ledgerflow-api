package io.github.samnascimento.ledgerflow.accounts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.samnascimento.ledgerflow.TestcontainersConfiguration;
import io.github.samnascimento.ledgerflow.shared.SupportedCurrency;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.converter.HttpMessageNotWritableException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Nenhuma rota desta fase movimenta saldo, então um controller de teste provoca os erros. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, AccountErrorHandlingTest.FailingController.class})
@ExtendWith(OutputCaptureExtension.class)
class AccountErrorHandlingTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void blockedAccountIsReportedAsUnprocessable() throws Exception {
        mockMvc.perform(get("/test/blocked"))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("ACCOUNT_BLOCKED"))
                .andExpect(jsonPath("$.detail")
                        .value("Uma ou mais contas envolvidas estão bloqueadas"));
    }

    @Test
    void unexpectedErrorDoesNotLeakInternalDetails() throws Exception {
        String body = mockMvc.perform(get("/test/failure"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(body).doesNotContain("internal-detail");
    }

    // A classe base do Spring trata essa exceção sem passar pelo tratamento geral, que loga.
    @Test
    void serverErrorRaisedBySpringMvcIsLogged(CapturedOutput output) throws Exception {
        String body = mockMvc.perform(get("/test/framework-failure"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(body).doesNotContain("framework-detail");
        assertThat(output).contains("Server error while handling request", "framework-detail");
    }

    @RestController
    static class FailingController {

        @GetMapping("/test/blocked")
        void blocked() {
            Account account = Account.openCustomer(
                    SupportedCurrency.BRL);
            account.block();
            account.credit(1);
        }

        @GetMapping("/test/failure")
        void failure() {
            throw new IllegalStateException("internal-detail " + UUID.randomUUID());
        }

        @GetMapping("/test/framework-failure")
        void frameworkFailure() {
            throw new HttpMessageNotWritableException("framework-detail");
        }
    }
}
