package com.medsol.appointment;

import com.medsol.support.WebTestSupport;
import com.medsol.security.MedsolUser;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Messagerie du cabinet, rappels de rendez-vous (WhatsApp), paramétrage des modèles de consultation. */
class RappelsEtMessagerieTest extends WebTestSupport {

    private UUID consultation(MedsolUser u, String pid) throws Exception {
        String loc = mvc.perform(post("/consultations/start").with(user(u)).with(csrf()).param("patientId", pid))
                .andReturn().getResponse().getRedirectedUrl();
        return UUID.fromString(loc.substring(loc.indexOf("c=") + 2));
    }

    private MedsolUser assistante() throws Exception {
        String email = "lot4-" + doctor.cabinetId() + "@test.com";
        mvc.perform(post("/settings/users").with(user(doctor)).with(csrf()).param("fullName", "Nadia").param("email", email).param("password", "un-mot-de-passe"));
        return (MedsolUser) accounts.loadUserByUsername(email);
    }

    @Test
    void chatRemindersAndConsultationSettings() throws Exception {
        MedsolUser assistante = assistante();
        String pid = patient(doctor, "Rappel");
        String patientId = pid;
        mvc.perform(post("/chat/messages").with(user(assistante)).with(csrf()).param("texte", "Patient arrivé [[patient:" + patientId + "|RAPPEL P]]"))
                .andExpect(jsonPath("$.miens").value(true));
        mvc.perform(get("/chat/messages").with(user(doctor)))
                .andExpect(jsonPath("$.nonLus").value(1)).andExpect(jsonPath("$.messages[0].nom").value("Nadia"))
                .andExpect(jsonPath("$.messages[0].miens").value(false));
        mvc.perform(post("/chat/lus").with(user(doctor)).with(csrf()));
        mvc.perform(get("/chat/messages").with(user(doctor))).andExpect(jsonPath("$.nonLus").value(0));
        MedsolUser autre = newDoctor("GENERAL");
        mvc.perform(get("/chat/messages").with(user(autre))).andExpect(jsonPath("$.messages.length()").value(0));

        // Rappels de demain : lien WhatsApp au format international du pays (Maroc : 212)
        mvc.perform(post("/patients/" + pid).with(user(doctor)).with(csrf()).param("nom", "Rappel").param("prenom", "P").param("telephone", "06 12 34 56 78"));
        String demain = java.time.LocalDate.now(java.time.ZoneId.of("Africa/Casablanca")).plusDays(1).toString();
        mvc.perform(post("/planning").with(user(assistante)).with(csrf()).param("forcer", "true")
                .param("patientId", pid).param("date", demain).param("heure", "10:00").param("duree", "30"));
        mvc.perform(get("/planning/rappels").with(user(assistante)))
                .andExpect(content().string(containsString("https://wa.me/212612345678?text=Bonjour%20P")));
        String rdv = text(doctor, "SELECT id::text FROM rendez_vous");
        mvc.perform(post("/planning/rappels/" + rdv).with(user(assistante)).with(csrf()).param("canal", "WHATSAPP").param("jour", demain))
                .andExpect(flash().attribute("succes", "Rappel noté."));
        mvc.perform(get("/planning/rappels").with(user(assistante))).andExpect(content().string(containsString("Rappelé : WHATSAPP")));

        // Paramètres › Consultation : masquer un modèle (pour ce cabinet seulement), ajouter un champ propre
        long ett = count(doctor, "SELECT id FROM type_champ_clinique WHERE nom = 'ETT'");
        mvc.perform(post("/settings/consultation/CHAMP/" + ett + "/masque").with(user(doctor)).with(csrf()).param("masque", "true"));
        mvc.perform(post("/settings/consultation/CHAMP").with(user(doctor)).with(csrf()).param("libelle", "Examen vasculaire"));
        mvc.perform(post("/settings/consultation/CONSTANTE").with(user(doctor)).with(csrf()).param("libelle", "Tour de taille").param("unite", "cm"));
        UUID c = consultation(doctor, pid);
        mvc.perform(get("/patients/" + pid + "/dossier").with(user(doctor)).param("onglet", "consultation").param("c", c.toString()))
                .andExpect(content().string(not(containsString("ETT / Échocardiographie"))))
                .andExpect(content().string(containsString("Examen vasculaire")))
                .andExpect(content().string(containsString("Tour de taille")));
        MedsolUser autreCardio = newDoctor("CARDIO");
        UUID c3 = consultation(autreCardio, patient(autreCardio, "Autre"));
        mvc.perform(get("/patients/" + text(autreCardio, "SELECT patient_id::text FROM consultation") + "/dossier").with(user(autreCardio))
                        .param("onglet", "consultation").param("c", c3.toString()))
                .andExpect(content().string(containsString("ETT / Échocardiographie")))
                .andExpect(content().string(not(containsString("Examen vasculaire"))));
    }
}
