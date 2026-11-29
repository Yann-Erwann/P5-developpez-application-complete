package com.openclassrooms.mddapi.identity.internal;

import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.lang.NonNull;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Isole le quota des inscriptions valides en remplaçant le service qui crée les comptes. */
class RegistrationControllerTests {
    /**
     * Épuise le quota d’une session et vérifie que le service reçoit encore une inscription d’un autre navigateur.
     *
     * @throws Exception si la requête MockMvc ne peut pas être exécutée
     */
    @Test
    void limitsAValidatedSessionBeforeHashingWithoutBlockingAnotherBrowserAtTheSameProxy() throws Exception {
        var service = mock(RegistrationService.class);
        when(service.register(any())).thenReturn(Optional.empty());
        var clock = new AtomicLong();
        var attempts = new RequestBudget(clock::get, 10, 60);
        var mvc = MockMvcBuilders.standaloneSetup(new RegistrationController(service, new ObjectMapper(), attempts)).build();
        var first = form(new MockHttpSession());
        for (int i = 0; i < 10; i++) {
            mvc.perform(first).andExpect(status().isConflict());
        }
        clock.set(TimeUnit.MILLISECONDS.toNanos(13_500));
        mvc.perform(first).andExpect(status().isTooManyRequests()).andExpect(header().string(HttpHeaders.RETRY_AFTER, "287"));
        verify(service, times(10)).register(any());
        mvc.perform(form(new MockHttpSession())).andExpect(status().isConflict());
    }

    @NonNull
    private MockHttpServletRequestBuilder form(@NonNull MockHttpSession session) {
        return post("/api/users").session(session).contentType(MediaType.APPLICATION_JSON_VALUE)
                .content("{\"username\":\"dev\",\"email\":\"dev@example.test\",\"password\":\"Example1!\"}");
    }
}
