package com.medsol.patient;

import com.medsol.security.MedsolUser;
import com.medsol.support.WebTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Fiches patients : création, recherche, doublons, modification, journal, validation, recherche globale. */
class PatientTest extends WebTestSupport {

    @BeforeEach
    void cabinetGeneraliste() { doctor = newDoctor("GENERAL"); }

    @Test
    void patientCrudSearchDuplicateAndAudit() throws Exception {
        String id = createPatient(doctor, "Alaoui", "Sara");

        mvc.perform(get("/patients").with(user(doctor)).param("q", "alao"))
                .andExpect(status().isOk()).andExpect(content().string(containsString("ALAOUI")));

        // htmx : fragment seul, sans la mise en page
        mvc.perform(get("/patients").with(user(doctor)).param("q", "sara").header("HX-Request", "true"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("<html"))))
                .andExpect(content().string(containsString("ALAOUI")));

        // doublon refusé, sauf confirmation explicite
        mvc.perform(post("/patients").with(user(doctor)).with(csrf())
                        .param("nom", "alaoui").param("prenom", "SARA").param("dateNaissance", "1980-05-17"))
                .andExpect(status().isOk()).andExpect(view().name("patients/form"));

        mvc.perform(post("/patients/" + id).with(user(doctor)).with(csrf())
                        .param("nom", "Alaoui").param("prenom", "Sarah"))
                .andExpect(status().is3xxRedirection());

        mvc.perform(get("/patients/" + id).with(user(doctor)))
                .andExpect(status().isOk()).andExpect(content().string(containsString("Sarah")));

        assertThat(count(doctor, "SELECT count(*) FROM journal_audit WHERE objet = 'patient' AND objet_id = ?", id))
                .isGreaterThanOrEqualTo(3);   // création, modification, lecture
    }

    @Test
    void patientFromAnotherCabinetIsNotFound() throws Exception {
        String id = createPatient(doctor, "Secret", "Patient");
        MedsolUser other = newDoctor("GENERAL");
        mvc.perform(get("/patients/" + id).with(user(other))).andExpect(status().isNotFound());
        mvc.perform(get("/patients").with(user(other)).param("q", "secret"))
                .andExpect(content().string(not(containsString("Secret"))));
    }

    @Test
    void invalidPatientIsRejected() throws Exception {
        mvc.perform(post("/patients").with(user(doctor)).with(csrf())
                        .param("nom", "").param("prenom", "X").param("telephone", "<script>"))
                .andExpect(status().isOk()).andExpect(view().name("patients/form"));
    }

    @Test
    void globalSearchFindsPatientsOfTheCabinetOnly() throws Exception {
        patient(doctor, "Recherchable");
        mvc.perform(get("/recherche").with(user(doctor)).param("q", "recherch"))
                .andExpect(status().isOk()).andExpect(content().string(containsString("RECHERCHABLE")));
        MedsolUser other = newDoctor("GENERAL");
        mvc.perform(get("/recherche").with(user(other)).param("q", "recherch"))
                .andExpect(content().string(not(containsString("RECHERCHABLE"))));
    }
}
