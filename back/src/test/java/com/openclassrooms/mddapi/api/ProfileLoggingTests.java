package com.openclassrooms.mddapi.api;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(OutputCaptureExtension.class)
@TestPropertySource(properties = "debug=true")
class ProfileLoggingTests extends SessionHttpFixture {

    @Test
    void keepsPrivateAccountAndSessionValuesOutOfDebugOutput(CapturedOutput output) throws Exception {
        var member = account();
        var session = authenticate(member);
        var profile = call("GET", "/api/me", session.cookie(), null, null);
        assertThat(profile.statusCode()).isEqualTo(200);
        assertThat(json.readTree(profile.body()).path("email").asText()).isEqualTo(member.email());

        String cookieValue = session.cookie().substring(session.cookie().indexOf('=') + 1);
        for (String value : List.of(member.email(), member.password(), cookieValue, session.token())) {
            assertThat(output.getAll().contains(value)).as("private value in application output").isFalse();
        }
    }
}
