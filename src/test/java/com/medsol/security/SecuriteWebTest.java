package com.medsol.security;

import com.medsol.support.WebTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Protections de toutes les pages : connexion obligatoire, en-têtes de sécurité, jeton CSRF. */
class SecuriteWebTest extends WebTestSupport {

    @BeforeEach
    void cabinetGeneraliste() { doctor = newDoctor("GENERAL"); }

    @Test
    void anonymousIsRedirectedToLogin() throws Exception {
        mvc.perform(get("/patients")).andExpect(status().is3xxRedirection());
    }

    @Test
    void securityHeaders() throws Exception {
        mvc.perform(get("/patients").with(user(doctor)))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().exists("Content-Security-Policy"))
                .andExpect(header().string("X-Frame-Options", "DENY"));
    }

    @Test
    void postWithoutCsrfIsRejected() throws Exception {
        mvc.perform(post("/patients").with(user(doctor)).param("nom", "A").param("prenom", "B"))
                .andExpect(status().isForbidden());
    }
}
