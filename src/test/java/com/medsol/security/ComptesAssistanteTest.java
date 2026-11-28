package com.medsol.security;

import com.medsol.support.WebTestSupport;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Rôles et comptes : l'assistante n'ouvre pas le dossier médical ; écran des utilisateurs ; règles des mots de passe. */
class ComptesAssistanteTest extends WebTestSupport {

    @Test
    void assistantCreatedByDoctorHasNoAccessToMedicalRecord() throws Exception {
        String pid = patient(doctor, "Dossier");
        mvc.perform(post("/settings/users").with(user(doctor)).with(csrf())
                        .param("fullName", "Assistante").param("email", "assist-" + doctor.cabinetId() + "@test.com").param("password", "un-mot-de-passe"))
                .andExpect(flash().attribute("done", "users.created"));
        MedsolUser assistant = (MedsolUser) accounts.loadUserByUsername("assist-" + doctor.cabinetId() + "@test.com");
        assertThat(assistant.role()).isEqualTo("SECRETAIRE");
        assertThat(assistant.cabinetId()).isEqualTo(doctor.cabinetId());

        for (String url : new String[]{"/patients", "/queue", "/planning", "/patients/" + pid}) {
            mvc.perform(get(url).with(user(assistant))).andExpect(status().isOk());
        }
        mvc.perform(get("/patients/" + pid + "/dossier").with(user(assistant))).andExpect(status().isForbidden());
        mvc.perform(post("/consultations/start").with(user(assistant)).with(csrf()).param("patientId", pid))
                .andExpect(status().isForbidden());
        mvc.perform(post("/patients/" + pid + "/allergies").with(user(assistant)).with(csrf()).param("nom", "x"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/settings/users").with(user(assistant))).andExpect(status().isForbidden());
    }

    @Test
    void usersScreenShowsAccountsAndChecksPasswordConfirmation() throws Exception {
        mvc.perform(post("/settings/users").with(user(doctor)).with(csrf()).param("fullName", "Salma").param("email", "s-" + doctor.cabinetId() + "@test.com")
                        .param("password", "un-mot-de-passe").param("confirmation", "autre-mot-de-passe"))
                .andExpect(flash().attribute("error", "users.password.mismatch"));
        mvc.perform(post("/settings/users").with(user(doctor)).with(csrf()).param("fullName", "Salma").param("email", "s-" + doctor.cabinetId() + "@test.com")
                        .param("password", "un-mot-de-passe").param("confirmation", "un-mot-de-passe"))
                .andExpect(flash().attribute("done", "users.created"));
        mvc.perform(get("/settings/users").with(user(doctor))).andExpect(status().isOk())
                .andExpect(content().string(containsString("Salma")))
                .andExpect(content().string(containsString("(vous)")))
                .andExpect(content().string(containsString("Dernière connexion")))
                .andExpect(content().string(containsString("parametres-menu")));
        for (String r : new String[]{"cabinet", "horaires", "actes", "consultation", "journal"}) {
            mvc.perform(get("/settings/" + r).with(user(doctor))).andExpect(status().isOk())
                    .andExpect(content().string(containsString("parametres-menu")));
        }
    }

    @Test
    void settingsAndPasswordRules() throws Exception {
        mvc.perform(get("/settings/cabinet").with(user(doctor))).andExpect(status().isOk());
        mvc.perform(get("/settings/users").with(user(doctor))).andExpect(status().isOk());
        mvc.perform(post("/settings/users").with(user(doctor)).with(csrf())
                        .param("fullName", "A").param("email", "short@phase2.com").param("password", "court"))
                .andExpect(flash().attribute("error", "users.password.short"));
        mvc.perform(post("/settings/users").with(user(doctor)).with(csrf())
                        .param("fullName", "A").param("email", doctor.email()).param("password", "un-mot-de-passe"))
                .andExpect(flash().attribute("error", "register.email.taken"));
        mvc.perform(post("/settings/users/" + doctor.id() + "/active").with(user(doctor)).with(csrf()).param("value", "false"))
                .andExpect(flash().attribute("error", "users.self"));
    }
}
