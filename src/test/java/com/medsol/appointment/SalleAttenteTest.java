package com.medsol.appointment;

import com.medsol.security.MedsolUser;
import com.medsol.support.WebTestSupport;
import com.medsol.tenant.TenantContext;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Salle d'attente : règles de la file, accueil du médecin qui ouvre la consultation du patient en attente. */
class SalleAttenteTest extends WebTestSupport {

    private UUID firstEntry(MedsolUser u, String patientId) {
        TenantContext.set(u.cabinetId());
        try {
            return jdbc.queryForObject("SELECT id FROM file_attente WHERE patient_id = ?::uuid", UUID.class, patientId);
        } finally { TenantContext.clear(); }
    }

    @Test
    void waitingRoomRules() throws Exception {
        String p1 = createPatient(doctor, "Un", "Patient");
        String p2 = createPatient(doctor, "Deux", "Patient");

        mvc.perform(post("/queue/add").with(user(doctor)).with(csrf()).param("patientId", p1)).andExpect(status().is3xxRedirection());
        mvc.perform(post("/queue/add").with(user(doctor)).with(csrf()).param("patientId", p2)).andExpect(status().is3xxRedirection());
        // doublon : refusé
        mvc.perform(post("/queue/add").with(user(doctor)).with(csrf()).param("patientId", p1))
                .andExpect(flash().attributeExists("error"));
        assertThat(count(doctor, "SELECT count(*) FROM file_attente")).isEqualTo(2);

        UUID e1 = firstEntry(doctor, p1), e2 = firstEntry(doctor, p2);
        mvc.perform(post("/queue/" + e1 + "/statut").with(user(doctor)).with(csrf())
                        .param("attendu", "EN_ATTENTE").param("nouveau", "EN_CONSULTATION"))
                .andExpect(status().isOk()).andExpect(content().string(containsString("En consultation")));
        // un seul patient en consultation à la fois
        mvc.perform(post("/queue/" + e2 + "/statut").with(user(doctor)).with(csrf())
                        .param("attendu", "EN_ATTENTE").param("nouveau", "EN_CONSULTATION"))
                .andExpect(content().string(containsString("déjà en consultation")));
        // action périmée (un autre poste l'a déjà fait)
        mvc.perform(post("/queue/" + e1 + "/statut").with(user(doctor)).with(csrf())
                        .param("attendu", "EN_ATTENTE").param("nouveau", "EN_CONSULTATION"))
                .andExpect(content().string(containsString("depuis un autre poste")));
        mvc.perform(post("/queue/" + e1 + "/statut").with(user(doctor)).with(csrf())
                .param("attendu", "EN_CONSULTATION").param("nouveau", "TERMINE"));
        mvc.perform(post("/queue/" + e2 + "/statut").with(user(doctor)).with(csrf())
                .param("attendu", "EN_ATTENTE").param("nouveau", "EN_CONSULTATION"));
        assertThat(count(doctor, "SELECT count(*) FROM file_attente WHERE statut = 'EN_CONSULTATION' AND patient_id = ?::uuid", p2)).isEqualTo(1);
        // remettre en attente, retirer
        mvc.perform(post("/queue/" + e2 + "/statut").with(user(doctor)).with(csrf())
                .param("attendu", "EN_CONSULTATION").param("nouveau", "EN_ATTENTE"));
        mvc.perform(post("/queue/" + e2 + "/retirer").with(user(doctor)).with(csrf()))
                .andExpect(content().string(not(containsString("Deux"))));
        // ajout htmx avec un état prioritaire, puis recherche : le patient est signalé déjà présent
        mvc.perform(post("/queue").with(user(doctor)).with(csrf()).param("patientId", p2).param("etat", "URGENT"))
                .andExpect(content().string(containsString("Urgent")));
        mvc.perform(get("/queue/recherche").with(user(doctor)).param("q", "deux"))
                .andExpect(content().string(containsString("Déjà dans la file")));
        mvc.perform(get("/queue/list").with(user(doctor)).header("HX-Request", "true"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("<html"))));
    }

    @Test
    void doctorHomeListsWaitingPatientsAndOpensTheirConsultation() throws Exception {
        String pid = patient(doctor, "Attente");
        mvc.perform(post("/queue/add").with(user(doctor)).with(csrf()).param("patientId", pid).param("motif", "tension"));
        mvc.perform(get("/").with(user(doctor)))
                .andExpect(content().string(not(containsString("href=\"/queue\""))))
                .andExpect(content().string(containsString("from-queue")));

        TenantContext.set(doctor.cabinetId());
        UUID entry;
        try { entry = jdbc.queryForObject("SELECT id FROM file_attente", UUID.class); } finally { TenantContext.clear(); }
        mvc.perform(post("/consultations/from-queue/" + entry).with(user(doctor)).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/patients/" + pid + "/dossier?onglet=consultation&c=*"));
        assertThat(count(doctor, "SELECT count(*) FROM file_attente WHERE statut = 'EN_CONSULTATION'")).isEqualTo(1);
        assertThat(count(doctor, "SELECT count(*) FROM consultation")).isEqualTo(1);

        String pid2 = patient(doctor, "Second");
        mvc.perform(post("/queue/add").with(user(doctor)).with(csrf()).param("patientId", pid2));
        TenantContext.set(doctor.cabinetId());
        UUID entry2;
        try { entry2 = jdbc.queryForObject("SELECT id FROM file_attente WHERE patient_id = ?::uuid", UUID.class, pid2); }
        finally { TenantContext.clear(); }
        mvc.perform(post("/consultations/from-queue/" + entry2).with(user(doctor)).with(csrf()))
                .andExpect(redirectedUrl("/")).andExpect(flash().attribute("error", "queue.busy"));
    }
}
