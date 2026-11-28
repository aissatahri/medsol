package com.medsol.appointment;

import com.medsol.security.MedsolUser;
import com.medsol.support.WebTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Planning comme sur le bureau : créneaux, transitions, report, horaires, arrivée en salle d'attente. */
class PlanningTest extends WebTestSupport {

    @BeforeEach
    void cabinetGeneraliste() { doctor = newDoctor("GENERAL"); }

    @Test
    void planningLikeTheDesktop() throws Exception {
        String p = createPatient(doctor, "Rdv", "Patient");
        String date = "2027-03-10";   // un mercredi

        mvc.perform(get("/planning").with(user(doctor))).andExpect(status().isOk())
                .andExpect(content().string(containsString("fullcalendar.min.js")));
        mvc.perform(post("/planning").with(user(doctor)).with(csrf())
                        .param("patientId", p).param("date", date).param("heure", "10:00").param("duree", "30"))
                .andExpect(header().string("HX-Trigger", "rdvChange"))
                .andExpect(content().string(containsString("Rendez-vous enregistré")));
        // créneau occupé : confirmation demandée, puis « enregistrer quand même » accepté (comme le bureau)
        mvc.perform(post("/planning").with(user(doctor)).with(csrf())
                        .param("patientId", p).param("date", date).param("heure", "10:15").param("duree", "30"))
                .andExpect(content().string(containsString("Créneau déjà occupé")));
        mvc.perform(post("/planning").with(user(doctor)).with(csrf())
                        .param("patientId", p).param("date", date).param("heure", "10:15").param("duree", "30").param("forcer", "true"))
                .andExpect(content().string(containsString("Rendez-vous enregistré")));
        assertThat(count(doctor, "SELECT count(*) FROM rendez_vous")).isEqualTo(2);

        // événements du calendrier (JSON) et indicateurs
        mvc.perform(get("/planning/evenements").with(user(doctor)).param("start", "2027-03-08").param("end", "2027-03-15"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].start").value("2027-03-10T10:00"));
        mvc.perform(get("/planning/indicateurs").with(user(doctor)).param("start", "2027-03-08").param("end", "2027-03-15"))
                .andExpect(content().string(containsString("rendez-vous")));

        UUID first = UUID.fromString(text(doctor, "SELECT id::text FROM rendez_vous ORDER BY debut LIMIT 1"));
        // transitions du bureau : Planifié → Confirmé permis, Planifié → Terminé refusé
        mvc.perform(post("/planning/" + first + "/statut").with(user(doctor)).with(csrf()).param("attendu", "PLANIFIE").param("nouveau", "CONFIRME"))
                .andExpect(content().string(containsString("Rendez-vous confirmé.")));
        mvc.perform(post("/planning/" + first + "/statut").with(user(doctor)).with(csrf()).param("attendu", "CONFIRME").param("nouveau", "TERMINE"))
                .andExpect(content().string(containsString("Passage impossible")));
        // état périmé (un autre poste l'a déjà changé)
        mvc.perform(post("/planning/" + first + "/statut").with(user(doctor)).with(csrf()).param("attendu", "PLANIFIE").param("nouveau", "ANNULE"))
                .andExpect(content().string(containsString("depuis un autre poste")));
        // glisser-déposer sur un créneau pris : refusé ; report par le panneau : journal
        mvc.perform(post("/planning/" + first + "/deplacer").with(user(doctor)).with(csrf())
                        .param("attendu", "CONFIRME").param("debut", "2027-03-10T10:15:00").param("fin", "2027-03-10T10:45:00"))
                .andExpect(jsonPath("$.ok").value(false));
        mvc.perform(post("/planning/" + first + "/reporter").with(user(doctor)).with(csrf())
                        .param("attendu", "CONFIRME").param("date", "2027-03-11").param("heure", "09:00").param("motif", "demande du patient"))
                .andExpect(content().string(containsString("Reporté au 11/03/2027 à 09:00")))
                .andExpect(content().string(containsString("Confirmé → Reporté")));
        assertThat(count(doctor, "SELECT count(*) FROM rdv_journal WHERE rdv_id = ?::uuid", first.toString())).isEqualTo(3);

        // horaires du cabinet : un dimanche demande une confirmation
        mvc.perform(post("/settings/horaires").with(user(doctor)).with(csrf()).param("d1_1", "09:00").param("f1_1", "13:00")
                .param("d3_1", "09:00").param("f3_1", "13:00")).andExpect(flash().attribute("done", "settings.saved"));
        mvc.perform(post("/planning").with(user(doctor)).with(csrf())
                        .param("patientId", p).param("date", "2027-03-14").param("heure", "10:00").param("duree", "30"))
                .andExpect(content().string(containsString("Le cabinet est fermé le dimanche")));
        mvc.perform(get("/planning").with(user(doctor)))
                .andExpect(content().string(containsString("lun. 09:00–13:00")));

        // arrivée d'un rendez-vous du jour : salle d'attente et « En cours »
        java.time.LocalDate aujourdhui = java.time.LocalDate.now(java.time.ZoneId.of("Africa/Casablanca"));
        mvc.perform(post("/planning").with(user(doctor)).with(csrf()).param("forcer", "true")
                .param("patientId", p).param("date", aujourdhui.toString()).param("heure", "08:00").param("duree", "15"));
        UUID duJour = UUID.fromString(text(doctor, "SELECT id::text FROM rendez_vous WHERE motif IS NULL ORDER BY cree_le DESC LIMIT 1"));
        mvc.perform(post("/planning/" + duJour + "/arrive").with(user(doctor)).with(csrf()))
                .andExpect(content().string(containsString("Ajouté(e) à la salle d")));
        assertThat(text(doctor, "SELECT statut FROM rendez_vous WHERE id = ?::uuid", duJour.toString())).isEqualTo("EN_COURS");
        assertThat(count(doctor, "SELECT count(*) FROM file_attente WHERE rdv_id = ?::uuid", duJour.toString())).isEqualTo(1);

        // autre cabinet : introuvable
        MedsolUser other = newDoctor("GENERAL");
        mvc.perform(get("/planning/" + first).with(user(other))).andExpect(status().isNotFound());
    }
}
