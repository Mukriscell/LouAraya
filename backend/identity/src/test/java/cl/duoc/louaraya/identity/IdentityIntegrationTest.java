package cl.duoc.louaraya.identity;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "spring.datasource.url=jdbc:h2:mem:identity_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.flyway.default-schema=public",
        "spring.flyway.schemas=public",
        "louaraya.demo-password=LouDemo2026!"
})
@AutoConfigureMockMvc
class IdentityIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcClient db;

    @Test
    void registrationCreatesClientAndStoresOnlyHashes() throws Exception {
        String input = """
                {"name":"Cliente de prueba","alias":"Caso.CLIENTE","password":"Prueba2026!","avatar":3,"role":"ADMIN"}
                """;
        String response = mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON).content(input))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.profile.alias").value("caso.cliente"))
                .andExpect(jsonPath("$.profile.role").value("CLIENT"))
                .andExpect(jsonPath("$.profile.avatar").value(3))
                .andExpect(jsonPath("$.profile.password").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        String token = json.readTree(response).path("token").asText();
        assertThat(token).hasSize(43);
        assertThat(db.sql("SELECT password_hash FROM profiles WHERE alias = 'caso.cliente'").query(String.class).single())
                .startsWith("$2a$").doesNotContain("Prueba2026!");
        long id = json.readTree(response).path("profile").path("id").asLong();
        assertThat(db.sql("SELECT token_hash FROM sessions WHERE profile_id = :id")
                .param("id", id).query(String.class).single()).hasSize(64).isNotEqualTo(token);
        mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON).content(input))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.alias").exists());
    }

    @Test
    void editingProfileRespectsRoleAndLogoutRevokesOnlyThatSession() throws Exception {
        String token = demoToken("cliente.demo");
        String otherToken = demoToken("cliente.demo");
        mvc.perform(patch("/profiles/me").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Cliente renombrado\",\"role\":\"ADMIN\",\"preferredCategory\":\"WEDDINGS\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Cliente renombrado"))
                .andExpect(jsonPath("$.role").value("CLIENT"))
                .andExpect(jsonPath("$.preferredCategory").value("WEDDINGS"));
        mvc.perform(patch("/profiles/me").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"preferredCategory\":null}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.preferredCategory").doesNotExist());
        mvc.perform(post("/auth/logout").header("Authorization", "Bearer " + token)).andExpect(status().isNoContent());
        mvc.perform(get("/profiles/me").header("Authorization", "Bearer " + token)).andExpect(status().isUnauthorized());
        mvc.perform(get("/profiles/me").header("Authorization", "Bearer " + otherToken)).andExpect(status().isOk());
    }

    @Test
    void authenticationRejectsMissingAndIncorrectCredentials() throws Exception {
        mvc.perform(get("/profiles/me")).andExpect(status().isUnauthorized());
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"alias\":\"admin.demo\",\"password\":\"incorrecta\"}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.message").isString());
        mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"alias\":\"sin-clave\",\"name\":\"Inválido\",\"password\":\"corta\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.password").exists());
    }

    @Test
    void demoUsersHaveFourDistinctRoles() throws Exception {
        login("cliente.demo", "LouDemo2026!").andExpect(status().isOk())
                .andExpect(jsonPath("$.profile.role").value("CLIENT"));
        login("admin.demo", "LouDemo2026!").andExpect(status().isOk())
                .andExpect(jsonPath("$.profile.role").value("ADMIN"));
        login("catalogo.demo", "LouDemo2026!").andExpect(status().isOk())
                .andExpect(jsonPath("$.profile.role").value("CATALOG_MANAGER"));
        login("bodega.demo", "LouDemo2026!").andExpect(status().isOk())
                .andExpect(jsonPath("$.profile.role").value("STOCK_MANAGER"));
    }

    @Test
    void recoveryCodeRotatesAndResetRevokesEveryPreviousSession() throws Exception {
        String alias = "recuperacion.prueba";
        String token = registerToken(alias);
        String otherToken = token(login(alias, "Prueba2026!").andExpect(status().isOk()));

        mvc.perform(post("/auth/recovery-code")).andExpect(status().isUnauthorized());
        String firstCode = recoveryCode(token);
        String stored = db.sql("SELECT recovery_code_hash FROM profiles WHERE alias = :alias")
                .param("alias", alias).query(String.class).single();
        assertThat(stored).matches("[a-f0-9]{64}").isNotEqualTo(firstCode);

        String activeCode = recoveryCode(otherToken);
        assertThat(activeCode).isNotEqualTo(firstCode);
        String invalidMessage = "El nombre de usuario o el código de recuperación no son válidos.";
        reset(alias, firstCode, "Nueva2026!").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(invalidMessage));
        reset("cuenta.inexistente", activeCode, "Nueva2026!").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(invalidMessage));
        reset(alias, "invalido", "Nueva2026!").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(invalidMessage));
        reset(alias, activeCode, "corta").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.newPassword").exists());

        reset(" RECUPERACION.PRUEBA ", " " + activeCode + " ", "Nueva2026!")
                .andExpect(status().isNoContent());
        for (String oldToken : new String[]{token, otherToken}) {
            mvc.perform(get("/profiles/me").header("Authorization", "Bearer " + oldToken))
                    .andExpect(status().isUnauthorized());
        }
        login(alias, "Prueba2026!").andExpect(status().isUnauthorized());
        login(alias, "Nueva2026!").andExpect(status().isOk());
        reset(alias, activeCode, "OtraClave2026!").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(invalidMessage));
        assertThat(db.sql("SELECT count(*) FROM profiles WHERE alias = :alias AND recovery_code_hash IS NOT NULL")
                .param("alias", alias).query(Integer.class).single()).isZero();
    }

    @Test
    void concurrentResetsWithTheSameCodeOnlySucceedOnce() throws Exception {
        String alias = "recuperacion.concurrencia";
        String code = recoveryCode(registerToken(alias));
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(() -> {
                ready.countDown();
                if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("No inició la prueba.");
                return reset(alias, code, "Primera2026!").andReturn().getResponse().getStatus();
            });
            var second = executor.submit(() -> {
                ready.countDown();
                if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("No inició la prueba.");
                return reset(alias, code, "Segunda2026!").andReturn().getResponse().getStatus();
            });
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(new Integer[]{first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)})
                    .containsExactlyInAnyOrder(204, 400);
        } finally {
            executor.shutdownNow();
        }
    }

    private String demoToken(String alias) throws Exception {
        return token(login(alias, "LouDemo2026!").andExpect(status().isOk()));
    }

    private String registerToken(String alias) throws Exception {
        var input = new IdentityService.Registration("Cliente de recuperación", alias, "Prueba2026!", 0, "", null);
        return token(mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(input))).andExpect(status().isCreated()));
    }

    private ResultActions login(String alias, String password) throws Exception {
        return mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(new IdentityService.Login(alias, password))));
    }

    private ResultActions reset(String alias, String code, String password) throws Exception {
        return mvc.perform(post("/auth/reset-password").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(new IdentityService.PasswordReset(alias, code, password))));
    }

    private String recoveryCode(String token) throws Exception {
        String response = mvc.perform(post("/auth/recovery-code").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(response).path("code").asText();
    }

    private String token(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString()).path("token").asText();
    }
}
