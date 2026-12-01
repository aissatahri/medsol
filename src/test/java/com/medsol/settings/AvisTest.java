package com.medsol.settings;

import com.medsol.security.MedsolUser;
import com.medsol.support.WebTestSupport;
import com.medsol.tenant.TenantContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Avis des médecins : laissés depuis leur compte, validés par la plateforme, publiés sur la page d'accueil seulement
 * avec l'accord du médecin, à partir de 3 avis, jamais ceux des comptes internes.
 */
class AvisTest extends WebTestSupport {

    @Autowired @Qualifier("proprietaire") JdbcTemplate proprietaire;

    @BeforeEach
    void sansAvis() { proprietaire.update("DELETE FROM avis"); }

    private MedsolUser admin() {
        return new MedsolUser(doctor.id(), doctor.cabinetId(), doctor.email(), doctor.passwordHash(), doctor.fullName(),
                doctor.role(), true, null, true);
    }

    private void donnerAvis(MedsolUser medecin, int note, String commentaire, boolean accord) throws Exception {
        mvc.perform(post("/settings/avis").with(user(medecin)).with(csrf()).param("note", "" + note).param("commentaire", commentaire)
                        .param("nomAffiche", "Dr Test T.").param("ville", "Oujda").param("accord", "" + accord))
                .andExpect(flash().attribute("done", "review.saved"));
    }

    private String idAvis(MedsolUser medecin) { return text(medecin, "SELECT id::text FROM avis"); }

    private void valider(String id, String statut) throws Exception {
        mvc.perform(post("/plateforme/avis/" + id).with(user(admin())).with(csrf()).param("statut", statut));
    }

    private String accueil() throws Exception {
        return mvc.perform(get("/")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    @Test
    void doctorLeavesAReviewThatWaitsForApproval() throws Exception {
        mvc.perform(get("/settings/avis").with(user(doctor))).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Votre note")));
        // note et commentaire contrôlés
        mvc.perform(post("/settings/avis").with(user(doctor)).with(csrf()).param("note", "6").param("commentaire", "Très bon logiciel pour le cabinet.")
                .param("nomAffiche", "Dr Test T.")).andExpect(flash().attribute("error", "review.error.note"));
        mvc.perform(post("/settings/avis").with(user(doctor)).with(csrf()).param("note", "5").param("commentaire", "Bien.")
                .param("nomAffiche", "Dr Test T.")).andExpect(flash().attribute("error", "review.error.comment"));

        donnerAvis(doctor, 5, "Ordonnances et agenda réunis : un vrai gain de temps.", true);
        assertThat(text(doctor, "SELECT statut FROM avis")).isEqualTo("EN_ATTENTE");
        mvc.perform(get("/settings/avis").with(user(doctor)))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("en attente de validation")));
        // un seul avis par compte : un second envoi le modifie
        donnerAvis(doctor, 4, "Ordonnances et agenda réunis : un vrai gain de temps, merci.", true);
        assertThat(count(doctor, "SELECT count(*) FROM avis")).isEqualTo(1);

        // le cabinet ne peut pas se publier lui-même
        TenantContext.set(doctor.cabinetId());
        try {
            assertThatThrownBy(() -> jdbc.update("UPDATE avis SET statut = 'PUBLIE'")).isInstanceOf(DataAccessException.class);
        } finally { TenantContext.clear(); }

        // l'assistante n'a pas accès à cette page
        String email = "avis-" + doctor.cabinetId() + "@test.com";
        mvc.perform(post("/settings/users").with(user(doctor)).with(csrf()).param("fullName", "Nadia").param("email", email).param("password", "un-mot-de-passe"));
        mvc.perform(get("/settings/avis").with(user((MedsolUser) accounts.loadUserByUsername(email)))).andExpect(status().isForbidden());

        // retrait par le médecin
        mvc.perform(post("/settings/avis/supprimer").with(user(doctor)).with(csrf())).andExpect(flash().attribute("done", "review.deleted"));
        assertThat(count(doctor, "SELECT count(*) FROM avis")).isZero();
    }

    @Test
    void homePageShowsApprovedReviewsWithConsentFromThreeOnwards() throws Exception {
        MedsolUser b = newDoctor("GENERAL"), c = newDoctor("CARDIO"), sansAccord = newDoctor("CARDIO"), interne = newDoctor("CARDIO");
        donnerAvis(doctor, 5, "AVIS-TEST-1 : le dossier patient est clair et rapide.", true);
        donnerAvis(b, 4, "AVIS-TEST-2 : la caisse et les factures sont simples.", true);
        donnerAvis(c, 5, "AVIS-TEST-3 : les ordonnances sont prêtes en un clic.", true);
        donnerAvis(sansAccord, 1, "AVIS-TEST-4 : avis privé, pas pour la page d'accueil.", false);
        donnerAvis(interne, 5, "AVIS-TEST-5 : compte interne de démonstration.", true);
        proprietaire.update("UPDATE cabinet SET interne = true WHERE id = ?", interne.cabinetId());

        assertThat(accueil()).doesNotContain("AVIS-TEST").doesNotContain("id=\"avis\"");
        valider(idAvis(doctor), "PUBLIE");
        valider(idAvis(b), "PUBLIE");
        assertThat(accueil()).as("moins de 3 avis publiés : section cachée").doesNotContain("AVIS-TEST");

        valider(idAvis(c), "PUBLIE");
        valider(idAvis(interne), "PUBLIE");
        // sans l'accord du médecin : publication refusée
        mvc.perform(post("/plateforme/avis/" + idAvis(sansAccord)).with(user(admin())).with(csrf()).param("statut", "PUBLIE"))
                .andExpect(flash().attributeExists("erreur"));
        assertThat(text(sansAccord, "SELECT statut FROM avis")).isEqualTo("EN_ATTENTE");

        String page = accueil();
        assertThat(page).contains("id=\"avis\"").contains("AVIS-TEST-1").contains("AVIS-TEST-2").contains("AVIS-TEST-3")
                .contains("4,7 / 5").contains("3 avis de médecins utilisateurs").contains("Note : 4 sur 5")
                .contains("Médecine générale").contains("Oujda")
                .doesNotContain("AVIS-TEST-4").doesNotContain("AVIS-TEST-5");

        // l'espace Plateforme liste tous les avis, avec l'absence d'accord signalée
        mvc.perform(get("/plateforme").with(user(admin()))).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("AVIS-TEST-4")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Publication non acceptée")));

        // modifié par le médecin : remis en attente, retiré de la page (plus que 2 avis publiés : section cachée)
        donnerAvis(c, 3, "AVIS-TEST-3 : les ordonnances sont prêtes en un clic, bravo.", true);
        assertThat(text(c, "SELECT statut FROM avis")).isEqualTo("EN_ATTENTE");
        assertThat(accueil()).doesNotContain("AVIS-TEST");
    }
}
