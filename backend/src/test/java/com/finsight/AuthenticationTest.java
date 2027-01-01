package com.finsight;

import com.fasterxml.jackson.databind.JsonNode;
import com.finsight.config.JwtConfig;
import com.finsight.security.JwtTokenProvider;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class AuthenticationTest extends IntegrationTest {

    @Test
    void missingOrInvalidTokensGet401SoTheClientKnowsToRefresh() throws Exception {
        assertThat(status(fetch("/api/accounts", null))).isEqualTo(401);
        assertThat(status(fetch("/api/accounts", "not-a-token"))).isEqualTo(401);
    }

    @Test
    void refreshTokenIssuesANewAccessTokenButCannotBeUsedAsOne() throws Exception {
        JsonNode data = body(send(post("/api/auth/register"), null,
                Map.of("name", "Test User", "email", "refresh@example.com", "password", "password123"))).get("data");
        String refreshToken = data.get("refreshToken").asText();

        assertThat(status(fetch("/api/accounts", refreshToken))).isEqualTo(401);
        MvcResult refreshed = send(post("/api/auth/refresh"), refreshToken, null);
        assertThat(status(refreshed)).isEqualTo(200);
        assertThat(status(fetch("/api/accounts", body(refreshed).at("/data/token").asText()))).isEqualTo(200);
    }

    @Test
    void invalidRefreshTokenIsRejected() throws Exception {
        assertThat(status(send(post("/api/auth/refresh"), "not-a-token", null))).isEqualTo(401);
    }

    @Test
    void wrongPasswordIsRejected() throws Exception {
        registerUser("login@example.com");

        assertThat(status(send(post("/api/auth/login"), null,
                Map.of("email", "login@example.com", "password", "wrong-password")))).isEqualTo(401);
    }

    @Test
    void shortSigningSecretsAreRefusedAtStartup() {
        JwtConfig config = new JwtConfig();
        config.setSecret("too-short");

        assertThatThrownBy(() -> new JwtTokenProvider(config)).hasMessageContaining("at least 32 bytes");
    }
}
