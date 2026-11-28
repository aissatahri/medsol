package com.medsol.dossier;

import com.medsol.support.WebTestSupport;
import com.medsol.security.MedsolUser;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Fichiers joints, courbes, fiche de soins, lettre, comptes rendus de spécialité, statistiques. */
class FichiersEtCourriersTest extends WebTestSupport {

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
    void attachmentsAreCheckedServedSafelyAndIsolated() throws Exception {
        String pid = patient(doctor, "Fichiers");
        MedsolUser assistante = assistante();
        MockMultipartFile pdf = new MockMultipartFile("fichier", "resultat.pdf", "application/pdf", "%PDF-1.4\n%test".getBytes());
        mvc.perform(multipart("/patients/" + pid + "/fichiers").file(pdf).param("categorie", "RESULTAT_ANALYSE").with(user(assistante)).with(csrf()))
                .andExpect(content().string(containsString("« resultat.pdf » ajouté")));
        MockMultipartFile faux = new MockMultipartFile("fichier", "virus.pdf", "application/pdf", "<script>alert(1)</script>".getBytes());
        mvc.perform(multipart("/patients/" + pid + "/fichiers").file(faux).with(user(doctor)).with(csrf()))
                .andExpect(content().string(containsString("Format refusé")));
        String f = text(doctor, "SELECT id::text FROM fichier");
        mvc.perform(get("/patients/" + pid + "/fichiers/" + f).with(user(doctor)))
                .andExpect(status().isOk()).andExpect(content().contentType("application/pdf"))
                .andExpect(header().string("Content-Security-Policy", containsString("sandbox")));
        MedsolUser autre = newDoctor("GENERAL");
        mvc.perform(get("/patients/" + pid + "/fichiers/" + f).with(user(autre))).andExpect(status().isNotFound());
        mvc.perform(get("/patients/" + pid + "/dossier").with(user(doctor)).param("onglet", "fichiers")).andExpect(status().isOk());
    }

    @Test
    void curvesCareSheetLetterAndSpecialtyReports() throws Exception {
        String pid = patient(doctor, "Courbes");
        UUID c = consultation(doctor, pid);
        long poids = count(doctor, "SELECT id FROM type_constante WHERE nom = 'POIDS' AND cabinet_id IS NULL");
        long ta = count(doctor, "SELECT id FROM type_constante WHERE nom = 'PRESSION_ARTERIELLE' AND cabinet_id IS NULL");
        long diag = count(doctor, "SELECT id FROM type_champ_clinique WHERE nom = 'DIAGNOSTIC_MEDICAL' AND cabinet_id IS NULL");
        mvc.perform(post("/consultations/" + c).with(user(doctor)).with(csrf())
                .param("s_" + poids, "82").param("x_" + ta + "_BRAS_GAUCHE", "14/9").param("c_" + diag, "HTA essentielle"));

        mvc.perform(get("/patients/" + pid + "/dossier/evolution").with(user(doctor)))
                .andExpect(content().string(containsString("Poids")))
                .andExpect(content().string(containsString("140")))      // 14/9 cm Hg → 140/90 mm Hg
                .andExpect(content().string(containsString("<svg")));
        mvc.perform(get("/patients/" + pid + "/dossier/fiche-soins").with(user(doctor)))
                .andExpect(status().isOk()).andExpect(content().contentType("application/pdf"));

        // Lettre : préremplie depuis la consultation ; comptes rendus de la cardiologie (ETT…)
        mvc.perform(get("/consultations/" + c + "/redaction/LETTRE").with(user(doctor)))
                .andExpect(content().string(containsString("HTA essentielle")));
        mvc.perform(get("/consultations/" + c + "/redaction/ETT").with(user(doctor)))
                .andExpect(content().string(containsString("FEVG")));
        mvc.perform(post("/consultations/" + c + "/redaction/ETT").with(user(doctor)).with(csrf())
                        .param("contenu", "FEVG 60 %").param("conclusion", "ETT normale").param("imprimer", "true"))
                .andExpect(status().isOk()).andExpect(content().contentType("application/pdf"));
        assertThat(text(doctor, "SELECT conclusion FROM redaction WHERE modele = 'ETT'")).isEqualTo("ETT normale");
        mvc.perform(get("/patients/" + pid + "/dossier").with(user(doctor)).param("onglet", "ordonnances"))
                .andExpect(content().string(containsString("Compte rendu ETT")));
        // l'ETT n'existe pas pour un médecin généraliste
        MedsolUser generaliste = newDoctor("GENERAL");
        UUID c2 = consultation(generaliste, patient(generaliste, "Gen"));
        mvc.perform(get("/consultations/" + c2 + "/redaction/ETT").with(user(generaliste))).andExpect(status().isNotFound());

        mvc.perform(get("/statistiques").with(user(doctor))).andExpect(status().isOk())
                .andExpect(content().string(containsString("Activité mois par mois")));
    }
}
