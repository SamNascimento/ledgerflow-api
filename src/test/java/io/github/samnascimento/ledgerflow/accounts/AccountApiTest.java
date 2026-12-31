package io.github.samnascimento.ledgerflow.accounts;

import static io.github.samnascimento.ledgerflow.shared.SupportedCurrency.BRL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.samnascimento.ledgerflow.TestcontainersConfiguration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AccountApiTest {

    private static final String ACCOUNTS = "/api/v1/accounts";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AccountRepository accounts;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void postOpensActiveCustomerAccountWithZeroBalance() throws Exception {
        String body = create("{\"currency\": \"BRL\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("CUSTOMER"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.currency").value("BRL"))
                .andExpect(jsonPath("$.balanceCents").value(0))
                .andExpect(jsonPath("$.createdAt").isString())
                .andReturn().getResponse().getContentAsString();

        Map<String, Object> fields = JsonPath.read(body, "$");
        assertThat(fields).containsOnlyKeys(
                "id", "type", "status", "currency", "balanceCents", "createdAt");
        assertThat(statusOf(UUID.fromString((String) fields.get("id")))).isEqualTo("ACTIVE");
    }

    @Test
    void locationHeaderPointsToTheCreatedAccount() throws Exception {
        var response = create("{\"currency\": \"BRL\"}").andReturn().getResponse();
        String created = response.getContentAsString();
        String id = JsonPath.read(created, "$.id");

        assertThat(response.getHeader("Location")).isEqualTo(ACCOUNTS + "/" + id);
        mockMvc.perform(get(response.getHeader("Location")))
                .andExpect(status().isOk())
                .andExpect(content().json(created, JsonCompareMode.STRICT));
    }

    @Test
    void postIgnoresFieldsChosenByTheClient() throws Exception {
        create("""
                {"currency": "BRL", "type": "CLEARING", "status": "BLOCKED", "balanceCents": 999}
                """)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("CUSTOMER"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.balanceCents").value(0));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"currency\": \"USD\"}",
            "{\"currency\": \"brl\"}",
            "{\"currency\": \"\"}",
            "{\"currency\": null}",
            "{}"
    })
    void currencyOtherThanBrlIsRejected(String body) throws Exception {
        assertProblem(create(body), 400, "INVALID_REQUEST", "A moeda deve ser BRL");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "null", "{\"currency\":", "[]"})
    void unreadableBodyIsRejected(String body) throws Exception {
        assertProblem(create(body), 400, "INVALID_REQUEST",
                "Corpo da requisição ausente ou inválido");
    }

    @Test
    void blockAndActivateChangeStatusAndMayBeRepeated() throws Exception {
        UUID id = accounts.save(Account.openCustomer(BRL)).getId();

        patchStatus(id, "block").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BLOCKED"));
        patchStatus(id, "block").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BLOCKED"));
        assertThat(statusOf(id)).isEqualTo("BLOCKED");
        assertThat(versionOf(id)).isEqualTo(1);

        patchStatus(id, "activate").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        patchStatus(id, "activate").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        assertThat(statusOf(id)).isEqualTo("ACTIVE");
        assertThat(versionOf(id)).isEqualTo(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET ", "PATCH /block", "PATCH /activate"})
    void unknownAccountIsNotFound(String route) throws Exception {
        String[] parts = route.split(" ", -1);
        String path = ACCOUNTS + "/" + UUID.randomUUID() + parts[1];

        assertProblem(
                mockMvc.perform(MockMvcRequestBuilders.request(HttpMethod.valueOf(parts[0]), path)),
                404, "ACCOUNT_NOT_FOUND", "Conta não encontrada")
                .andExpect(jsonPath("$.title").value("Recurso não encontrado"))
                .andExpect(jsonPath("$.instance").value(path));
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET ", "PATCH /block", "PATCH /activate"})
    void idThatIsNotUuidIsRejected(String route) throws Exception {
        String[] parts = route.split(" ", -1);

        assertProblem(
                mockMvc.perform(MockMvcRequestBuilders.request(
                        HttpMethod.valueOf(parts[0]), ACCOUNTS + "/abc" + parts[1])),
                400, "INVALID_REQUEST", "O ID da conta deve ser um UUID válido");
    }

    @Test
    void clearingAccountCannotBeBlocked() throws Exception {
        UUID id = accounts.save(Account.openClearing(BRL)).getId();

        assertProblem(patchStatus(id, "block"), 422, "INVALID_OPERATION",
                "A conta interna não pode ser bloqueada");
        assertThat(statusOf(id)).isEqualTo("ACTIVE");
    }

    @Test
    void unsupportedMethodAndMediaTypeAreReportedInPortuguese() throws Exception {
        assertProblem(mockMvc.perform(get(ACCOUNTS)), 405, "METHOD_NOT_ALLOWED",
                "Método não permitido para este recurso")
                .andExpect(header().string("Allow", "POST"));
        assertProblem(
                mockMvc.perform(post(ACCOUNTS).contentType(MediaType.TEXT_PLAIN).content("BRL")),
                415, "UNSUPPORTED_MEDIA_TYPE",
                "O corpo deve ser enviado como application/json");
        assertProblem(mockMvc.perform(get("/api/v1/unknown")), 404, "RESOURCE_NOT_FOUND",
                "Recurso não encontrado");
    }

    private ResultActions create(String body) throws Exception {
        return mockMvc.perform(post(ACCOUNTS)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions patchStatus(UUID id, String action) throws Exception {
        return mockMvc.perform(patch(ACCOUNTS + "/{id}/{action}", id, action));
    }

    private static ResultActions assertProblem(ResultActions result, int httpStatus, String code,
            String detail) throws Exception {
        return result.andExpect(status().is(httpStatus))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(httpStatus))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.detail").value(detail))
                .andExpect(jsonPath("$.instance").isString());
    }

    private String statusOf(UUID id) {
        return jdbc.queryForObject("SELECT status FROM accounts WHERE id = ?", String.class, id);
    }

    private long versionOf(UUID id) {
        return jdbc.queryForObject("SELECT version FROM accounts WHERE id = ?", Long.class, id);
    }
}
