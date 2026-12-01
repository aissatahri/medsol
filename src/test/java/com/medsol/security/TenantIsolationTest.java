package com.medsol.security;

import com.medsol.support.WebTestSupport;
import com.medsol.cabinet.RegistrationForm;
import com.medsol.config.RolesConnexion;
import com.medsol.security.MedsolUser;
import com.medsol.tenant.TenantContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Isolation des cabinets : rôles de connexion, RLS forcée sur chaque table, accès croisés par SQL et par URL directe. */
class TenantIsolationTest extends WebTestSupport {

    @Autowired @Qualifier("proprietaire") JdbcTemplate proprietaire;
    @Autowired @Qualifier("plateforme") JdbcTemplate plateforme;
    @Value("${medsol.db.url}") String url;
    @Value("${medsol.db.user}") String owner;
    @Value("${medsol.db.app-user}") String appUser;
    @Value("${medsol.db.app-password}") String appPassword;
    @Value("${medsol.db.plateforme-user}") String plateformeUser;
    @Value("${medsol.db.plateforme-password}") String plateformePassword;

    private UUID cabinet(String name, String email) {
        RegistrationForm f = new RegistrationForm();
        f.setCabinetName(name); f.setDoctorName("Dr " + name); f.setEmail(email);
        f.setPassword("motdepasse-long"); f.setCountry("MA"); f.setSpecialty("CARDIO");
        return registration.register(f, "fr");
    }

    private void addPatient(UUID cabinet, String nom) {
        TenantContext.set(cabinet);
        try {
            jdbc.update("INSERT INTO patient (cabinet_id, nom, prenom) VALUES (?, ?, 'X')", cabinet, nom);
        } finally { TenantContext.clear(); }
    }

    private long countPatients(UUID cabinet) {
        TenantContext.set(cabinet);
        try { return jdbc.queryForObject("SELECT count(*) FROM patient", Long.class); }
        finally { TenantContext.clear(); }
    }

    @Test
    void cabinetsAreIsolated() {
        UUID a = cabinet("A", "a@test.com");
        UUID b = cabinet("B", "b@test.com");
        addPatient(a, "Alpha"); addPatient(a, "Beta"); addPatient(b, "Gamma");

        assertThat(countPatients(a)).isEqualTo(2);
        assertThat(countPatients(b)).isEqualTo(1);
    }

    @Test
    void noTenantSeesNothing() {
        UUID a = cabinet("C", "c@test.com");
        addPatient(a, "Delta");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM patient", Long.class)).isZero();
    }

    @Test
    void cannotWriteInAnotherCabinet() {
        UUID a = cabinet("D", "d@test.com");
        UUID b = cabinet("E", "e@test.com");
        TenantContext.set(a);
        try {
            assertThatThrownBy(() ->
                    jdbc.update("INSERT INTO patient (cabinet_id, nom, prenom) VALUES (?, 'Intrus', 'X')", b))
                    .isInstanceOf(DataAccessException.class);
        } finally { TenantContext.clear(); }
    }

    @Test
    void emailsAreUniquePlatformWide() {
        cabinet("F", "f@test.com");
        assertThat(registration.emailTaken("F@TEST.com")).isTrue();
    }

    @Test
    void auditLogCannotBeAltered() {
        UUID a = cabinet("G", "g@test.com");
        TenantContext.set(a);
        try {
            jdbc.update("INSERT INTO journal_audit (cabinet_id, action, objet) VALUES (?, 'TEST', 'x')", a);
            assertThatThrownBy(() -> jdbc.update("UPDATE journal_audit SET action = 'X'"))
                    .isInstanceOf(DataAccessException.class);
            assertThatThrownBy(() -> jdbc.update("DELETE FROM journal_audit"))
                    .isInstanceOf(DataAccessException.class);
        } finally { TenantContext.clear(); }
    }

    // ── Rôles de connexion ──────────────────────────────────────────────────────────────────────────────

    @Test
    void loginRolesCannotBypassRlsNorBecomeTheOwner() throws SQLException {
        for (String[] r : new String[][]{{appUser, appPassword}, {plateformeUser, plateformePassword}}) {
            try (Connection c = DriverManager.getConnection(url, r[0], r[1])) {
                var rs = c.createStatement().executeQuery(
                        "SELECT rolsuper, rolbypassrls, current_user = session_user FROM pg_roles WHERE rolname = current_user");
                rs.next();
                assertThat(rs.getBoolean(1)).as(r[0] + " super-utilisateur").isFalse();
                assertThat(rs.getBoolean(2)).as(r[0] + " BYPASSRLS").isFalse();
                assertThat(c.getAutoCommit()).isTrue();
                assertThatThrownBy(() -> c.createStatement().execute("SET ROLE " + owner)).isInstanceOf(SQLException.class);
                assertThatThrownBy(() -> c.createStatement().execute("SET SESSION AUTHORIZATION " + owner)).isInstanceOf(SQLException.class);
                c.createStatement().execute("RESET ROLE");
                rs = c.createStatement().executeQuery("SELECT current_user");
                rs.next();
                assertThat(rs.getString(1)).isEqualTo(r[0]);
            }
        }
        // le contrôle du démarrage refuse un rôle qui contourne la RLS, ou le propriétaire lui-même
        try (Connection c = DriverManager.getConnection(url, owner, proprietairePassword())) {
            c.createStatement().execute("DROP ROLE IF EXISTS essai_contournement");
            c.createStatement().execute("CREATE ROLE essai_contournement LOGIN BYPASSRLS IN ROLE medsol_app");
            try {
                assertThatThrownBy(() -> RolesConnexion.verifier(c, "essai_contournement", "medsol_app"))
                        .hasMessageContaining("BYPASSRLS");
                assertThatThrownBy(() -> RolesConnexion.verifier(c, owner, "medsol_app"))
                        .hasMessageContaining("propriétaire");
                RolesConnexion.verifier(c, appUser, "medsol_app");
                RolesConnexion.verifier(c, plateformeUser, "medsol_plateforme");
            } finally {
                c.createStatement().execute("DROP ROLE essai_contournement");
            }
        }
    }

    private String proprietairePassword() {
        return ctx.getEnvironment().getProperty("medsol.db.password");
    }

    // ── Catalogue : RLS activée et forcée, politiques filtrées sur le cabinet courant ───────────────────

    private List<String> tablesDesCabinets() {
        return proprietaire.queryForList("""
                SELECT c.relname FROM pg_class c JOIN pg_attribute a ON a.attrelid = c.oid
                WHERE c.relnamespace = 'public'::regnamespace AND c.relkind = 'r' AND a.attname = 'cabinet_id' AND NOT a.attisdropped
                ORDER BY 1""", String.class);
    }

    @Test
    void everyCabinetTableHasForcedRowLevelSecurity() {
        List<String> tables = tablesDesCabinets();
        assertThat(tables).hasSizeGreaterThan(35).contains("patient", "fichier", "abonnement_rappel", "essai_email");
        assertThat(proprietaire.queryForList("""
                SELECT relname FROM pg_class WHERE relnamespace = 'public'::regnamespace AND relkind = 'r'
                  AND (relname = ANY (?) OR relname IN ('cabinet', 'type_constante_cle'))
                  AND NOT (relrowsecurity AND relforcerowsecurity)""", String.class, (Object) tables.toArray(new String[0])))
                .as("tables sans ENABLE + FORCE ROW LEVEL SECURITY").isEmpty();
        // tables sans RLS (catalogues communs, comptes de la plateforme) : jamais modifiables par un cabinet
        assertThat(proprietaire.queryForList("""
                SELECT relname FROM pg_class WHERE relnamespace = 'public'::regnamespace AND relkind = 'r' AND NOT relrowsecurity
                  AND relname <> 'flyway_schema_history'
                  AND has_table_privilege('medsol_app', oid, 'INSERT, UPDATE, DELETE, TRUNCATE')""", String.class))
                .as("tables sans RLS modifiables par medsol_app").isEmpty();
        // chaque politique qui s'applique aux cabinets filtre sur le cabinet courant
        assertThat(proprietaire.queryForList("""
                SELECT tablename || '.' || policyname FROM pg_policies WHERE schemaname = 'public'
                  AND roles && ARRAY['public', 'medsol_app']::name[] AND policyname <> 'type_constante_cle_lecture'
                  AND NOT (coalesce(qual, '') || coalesce(with_check, '')) LIKE '%current_cabinet()%'""", String.class))
                .as("politiques des cabinets sans current_cabinet()").isEmpty();
    }

    // ── Accès croisés par SQL, sur toutes les tables qui ont un cabinet_id ──────────────────────────────

    /** Remplit le cabinet du médecin : patient, consultation, ordonnance, actes, encaissement, facture, fichier, rendez-vous… */
    private record Donnees(String patient, UUID consultation, String fichier, UUID rdv) {}

    private Donnees remplir(MedsolUser medecin, String nom) throws Exception {
        String pid = patient(medecin, nom);
        mvc.perform(post("/patients/" + pid + "/allergies").with(user(medecin)).with(csrf()).param("nom", "Pénicilline"));
        mvc.perform(post("/patients/" + pid + "/antecedents").with(user(medecin)).with(csrf()).param("description", "HTA").param("type", "MEDICAL"));
        mvc.perform(post("/queue/add").with(user(medecin)).with(csrf()).param("patientId", pid));
        String loc = mvc.perform(post("/consultations/start").with(user(medecin)).with(csrf()).param("patientId", pid))
                .andReturn().getResponse().getRedirectedUrl();
        UUID c = UUID.fromString(loc.substring(loc.indexOf("c=") + 2));
        long med = proprietaire.queryForObject("SELECT id FROM medicament WHERE cabinet_id IS NULL ORDER BY id LIMIT 1", Long.class);
        mvc.perform(post("/consultations/" + c + "/ordonnance").with(user(medecin)).with(csrf())
                .param("medicamentId", String.valueOf(med)).param("dose", "1 cp").param("duree", "1 mois"));
        mvc.perform(post("/settings/actes").with(user(medecin)).with(csrf()).param("nom", "Consultation").param("prix", "300"));
        String acte = text(medecin, "SELECT id::text FROM acte WHERE nom = 'Consultation'");
        mvc.perform(post("/consultations/" + c + "/actes").with(user(medecin)).with(csrf()).param("a_" + acte, "paye"));
        mvc.perform(post("/caisse/" + c + "/encaisser").with(user(medecin)).with(csrf()).param("montant", "100").param("mode", "ESPECES"));
        mvc.perform(post("/patients/" + pid + "/facture").with(user(medecin)).with(csrf())
                .param("date", LocalDate.now().toString()).param("acte_" + acte, "1").param("prix_" + acte, "300"));
        mvc.perform(multipart("/patients/" + pid + "/fichiers").file(new MockMultipartFile("fichier", "bilan.pdf", "application/pdf",
                "%PDF-1.4\n%isolation".getBytes())).param("categorie", "RESULTAT_ANALYSE").with(user(medecin)).with(csrf()));
        mvc.perform(post("/planning").with(user(medecin)).with(csrf()).param("forcer", "true").param("patientId", pid)
                .param("date", LocalDate.now().plusDays(2).toString()).param("heure", "10:00").param("duree", "30"));
        mvc.perform(post("/chat/messages").with(user(medecin)).with(csrf()).param("texte", "Message de " + nom));
        mvc.perform(get("/patients/" + pid).with(user(medecin)));   // journal d'audit
        return new Donnees(pid, c, text(medecin, "SELECT id::text FROM fichier WHERE patient_id = ?::uuid", pid),
                UUID.fromString(text(medecin, "SELECT id::text FROM rendez_vous WHERE patient_id = ?::uuid", pid)));
    }

    /** Écriture : nombre de lignes touchées, 0 si le droit est refusé. */
    private int ecrire(String sql, Object... args) {
        try { return jdbc.update(sql, args); } catch (DataAccessException refus) { return 0; }
    }

    /** Lecture : nombre de lignes vues, 0 si le droit est refusé (tables réservées à la plateforme). */
    private long lire(String sql, Object... args) {
        try { return jdbc.queryForObject(sql, Long.class, args); } catch (DataAccessException refus) { return 0; }
    }

    @Test
    void aCabinetCannotReadUpdateOrDeleteRowsOfAnotherInAnyTable() throws Exception {
        remplir(doctor, "Isolement");                 // cabinet B (et ceux des autres tests)
        MedsolUser a = newDoctor("GENERAL");
        remplir(a, "Voisin");                         // cabinet A, pour que ses propres tables ne soient pas vides

        List<String> vides = new ArrayList<>();
        for (String t : tablesDesCabinets()) {
            long autres = proprietaire.queryForObject("SELECT count(*) FROM " + t + " WHERE cabinet_id <> ?", Long.class, a.cabinetId());
            if (autres == 0) vides.add(t);
            TenantContext.set(a.cabinetId());
            try {
                assertThat(lire("SELECT count(*) FROM " + t + " WHERE cabinet_id <> ?", a.cabinetId()))
                        .as("lecture de " + t + " d'un autre cabinet").isZero();
                assertThat(ecrire("UPDATE " + t + " SET cabinet_id = cabinet_id WHERE cabinet_id <> ?", a.cabinetId()))
                        .as("modification de " + t + " d'un autre cabinet").isZero();
                assertThat(ecrire("DELETE FROM " + t + " WHERE cabinet_id <> ?", a.cabinetId()))
                        .as("suppression de " + t + " d'un autre cabinet").isZero();
            } finally { TenantContext.clear(); }
            assertThat(proprietaire.queryForObject("SELECT count(*) FROM " + t + " WHERE cabinet_id <> ?", Long.class, a.cabinetId()))
                    .as("lignes des autres cabinets dans " + t).isEqualTo(autres);
        }
        TenantContext.set(a.cabinetId());
        try {
            assertThat(jdbc.queryForObject("SELECT count(*) FROM cabinet", Long.class)).isEqualTo(1);
            assertThat(ecrire("UPDATE cabinet SET nom = nom WHERE id <> ?", a.cabinetId())).isZero();
            assertThat(ecrire("DELETE FROM cabinet WHERE id <> ?", a.cabinetId())).isZero();
        } finally { TenantContext.clear(); }
        // les tables métier essentielles ont bien des lignes d'autres cabinets : le test porte sur de vraies données
        assertThat(vides).doesNotContain("patient", "consultation", "prescription", "allergie", "antecedent", "file_attente",
                "acte", "consultation_acte", "versement", "facture", "fichier", "rendez_vous", "message", "journal_audit", "utilisateur");
    }

    @Test
    void platformRoleOnlySeesWhatItNeeds() {
        for (String sql : new String[]{"SELECT count(*) FROM consultation", "SELECT count(*) FROM prescription",
                "SELECT count(*) FROM fichier", "SELECT count(*) FROM antecedent", "SELECT count(*) FROM versement",
                "SELECT nom FROM patient LIMIT 1", "SELECT identifiant_national FROM patient LIMIT 1",
                "SELECT mot_de_passe FROM utilisateur LIMIT 1", "SELECT motif FROM rendez_vous LIMIT 1"}) {
            assertThatThrownBy(() -> plateforme.queryForList(sql)).as(sql).isInstanceOf(DataAccessException.class);
        }
        assertThatThrownBy(() -> plateforme.update("DELETE FROM patient")).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> plateforme.update("UPDATE cabinet SET nom = 'x'")).isInstanceOf(DataAccessException.class);
        // avis des médecins : la plateforme valide, mais ne réécrit jamais le texte
        assertThatThrownBy(() -> plateforme.update("UPDATE avis SET commentaire = 'x'")).isInstanceOf(DataAccessException.class);
        assertThat(plateforme.queryForObject("SELECT count(*) FROM patient", Long.class)).isNotNull();
    }

    // ── URL directes vers les données d'un autre cabinet ────────────────────────────────────────────────

    @Test
    void directUrlsToAnotherCabinetsDataAreRefused() throws Exception {
        Donnees b = remplir(doctor, "Zarqaoui");
        MedsolUser a = newDoctor("GENERAL");
        String p = "/patients/" + b.patient(), c = "/consultations/" + b.consultation();

        List<MockHttpServletRequestBuilder> lectures = List.of(get(p), get(p + "/edit"), get(p + "/dossier"),
                get(p + "/dossier").param("onglet", "ordonnances"), get(p + "/dossier/evolution"), get(p + "/dossier/fiche-soins"),
                get(p + "/fichiers"), get(p + "/fichiers/" + b.fichier()), get(p + "/export"), get(p + "/facture"),
                get(p + "/allergies/bandeau"), get(c + "/ordonnance"), get(c + "/documents/ordonnance"),
                get(c + "/documents/analyse"), get(c + "/documents/imagerie"), get(c + "/documents/certificat"),
                get("/caisse/" + b.consultation() + "/recu"), get("/caisse/" + b.consultation() + "/facture"),
                get("/planning/" + b.rdv()), get("/planning/patient/" + b.patient()));
        for (MockHttpServletRequestBuilder r : lectures) {
            MvcResult res = mvc.perform(r.with(user(a))).andReturn();
            String uri = res.getRequest().getRequestURI();
            assertThat(res.getResponse().getStatus()).as(uri).isNotEqualTo(200);
            assertThat(res.getResponse().getContentAsString(StandardCharsets.UTF_8)).as(uri).doesNotContain("Zarqaoui");
        }
        // exports et listes du cabinet A : rien du cabinet B
        for (String u : new String[]{"/caisse/export/consultations", "/caisse/export/versements", "/patients", "/caisse", "/planning"}) {
            assertThat(mvc.perform(get(u).with(user(a))).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8))
                    .as(u).doesNotContain("Zarqaoui");
        }
        assertThat(mvc.perform(get("/patients/recherche").param("q", "Zarq").with(user(a))).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8)).doesNotContain("Zarqaoui");

        // modifications et suppressions par URL directe : sans effet
        List<MockHttpServletRequestBuilder> ecritures = List.of(
                post(p).param("nom", "Pirate").param("prenom", "P").param("consentement", "true"),
                post(p + "/archive"), post(p + "/fichiers/" + b.fichier() + "/supprimer"),
                post(p + "/dossier/consultations/" + b.consultation() + "/supprimer"),
                post(p + "/allergies").param("nom", "Intrus"),
                post(c + "/ordonnance").param("medicamentId", "1").param("dose", "x"),
                post("/planning/" + b.rdv() + "/statut").param("statut", "ANNULE"),
                post("/caisse/" + b.consultation() + "/encaisser").param("montant", "10").param("mode", "ESPECES"));
        for (MockHttpServletRequestBuilder r : ecritures) {
            mvc.perform(r.with(user(a)).with(csrf()));
        }
        Map<String, Object> patient = proprietaire.queryForMap("SELECT nom, archive FROM patient WHERE id = ?::uuid", b.patient());
        assertThat(patient).containsEntry("nom", "Zarqaoui").containsEntry("archive", false);
        assertThat(proprietaire.queryForObject("SELECT count(*) FROM fichier WHERE id = ?::uuid", Long.class, b.fichier())).isEqualTo(1);
        assertThat(proprietaire.queryForObject("SELECT supprimee_le IS NULL FROM consultation WHERE id = ?", Boolean.class, b.consultation())).isTrue();
        assertThat(proprietaire.queryForObject("SELECT count(*) FROM allergie WHERE patient_id = ?::uuid", Long.class, b.patient())).isEqualTo(1);
        assertThat(proprietaire.queryForObject("SELECT count(*) FROM prescription WHERE consultation_id = ?", Long.class, b.consultation())).isEqualTo(1);
        assertThat(proprietaire.queryForObject("SELECT statut FROM rendez_vous WHERE id = ?", String.class, b.rdv())).isNotEqualTo("ANNULE");
        assertThat(proprietaire.queryForObject("SELECT count(*) FROM versement WHERE consultation_id = ?", Long.class, b.consultation())).isEqualTo(1);
        assertThat(proprietaire.queryForObject("SELECT count(*) FROM patient WHERE cabinet_id = ?", Long.class, a.cabinetId())).isZero();
    }
}
