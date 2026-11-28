package com.medsol.web;

import com.medsol.support.WebTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Les écrans principaux s'affichent. */
class PagesTest extends WebTestSupport {

    @BeforeEach
    void cabinetGeneraliste() { doctor = newDoctor("GENERAL"); }

    @Test
    void pagesRender() throws Exception {
        for (String url : new String[]{"/", "/patients", "/patients/new", "/queue", "/planning"}) {
            mvc.perform(get(url).with(user(doctor))).andExpect(status().isOk());
        }
    }
}
