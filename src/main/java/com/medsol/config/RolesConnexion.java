package com.medsol.config;

import org.flywaydb.core.api.callback.Callback;
import org.flywaydb.core.api.callback.Context;
import org.flywaydb.core.api.callback.Event;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * Rôles de connexion de l'application, sur la connexion de Flyway (propriétaire du schéma).
 * Avant les migrations : si Flyway est super-utilisateur (développement, tests, Docker), crée ou met à jour les rôles
 * avec leur mot de passe ; en production, installer.sh s'en charge (en tant que postgres).
 * Après les migrations : refuse de démarrer si un rôle peut contourner la RLS ou devenir le propriétaire.
 */
@Component
public class RolesConnexion implements Callback {

    private final String appUser, appPassword, plateformeUser, plateformePassword;

    public RolesConnexion(@Value("${medsol.db.app-user}") String appUser,
                          @Value("${medsol.db.app-password}") String appPassword,
                          @Value("${medsol.db.plateforme-user}") String plateformeUser,
                          @Value("${medsol.db.plateforme-password}") String plateformePassword) {
        this.appUser = appUser;
        this.appPassword = appPassword;
        this.plateformeUser = plateformeUser;
        this.plateformePassword = plateformePassword;
    }

    @Override
    public boolean supports(Event event, Context context) {
        return event == Event.BEFORE_MIGRATE || event == Event.AFTER_MIGRATE;
    }

    @Override
    public boolean canHandleInTransaction(Event event, Context context) { return true; }

    @Override
    public String getCallbackName() { return "RolesConnexion"; }

    @Override
    public void handle(Event event, Context context) {
        try {
            Connection c = context.getConnection();
            if (event == Event.BEFORE_MIGRATE) {
                if (vrai(c, "SELECT rolsuper FROM pg_roles WHERE rolname = current_user")) {
                    creer(c, appUser, appPassword);
                    creer(c, plateformeUser, plateformePassword);
                }
            } else {
                verifier(c, appUser, "medsol_app");
                verifier(c, plateformeUser, "medsol_plateforme");
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Rôles de connexion : " + e.getMessage(), e);
        }
    }

    private static void creer(Connection c, String role, String motDePasse) throws SQLException {
        if (motDePasse == null || motDePasse.isBlank()) return;   // DataSourceConfig signale le manque
        String options = "LOGIN NOSUPERUSER NOBYPASSRLS NOCREATEROLE NOCREATEDB NOREPLICATION INHERIT PASSWORD %L";
        String sql = vrai(c, "SELECT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = ?)", role)
                ? "SELECT format('ALTER ROLE %I " + options + "', ?::text, ?::text)"
                : "SELECT format('CREATE ROLE %I " + options + "', ?::text, ?::text)";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, role);
            ps.setString(2, motDePasse);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                c.createStatement().execute(rs.getString(1));
            }
        }
    }

    /** Rôle de connexion sûr : LOGIN, ni super-utilisateur ni BYPASSRLS, sans accès au propriétaire ni à un tel rôle. */
    public static void verifier(Connection c, String role, String groupe) throws SQLException {
        String erreur = texte(c, """
                SELECT CASE
                    WHEN r.oid IS NULL THEN 'rôle inexistant'
                    WHEN r.rolname = current_user THEN 'c''est le propriétaire du schéma'
                    WHEN NOT r.rolcanlogin THEN 'pas de LOGIN'
                    WHEN r.rolsuper OR r.rolbypassrls THEN 'super-utilisateur ou BYPASSRLS'
                    WHEN pg_has_role(r.oid, current_user, 'MEMBER') THEN 'peut devenir le propriétaire (SET ROLE)'
                    WHEN EXISTS (SELECT 1 FROM pg_roles s WHERE (s.rolsuper OR s.rolbypassrls) AND s.oid <> r.oid
                                 AND pg_has_role(r.oid, s.oid, 'MEMBER')) THEN 'membre d''un rôle qui contourne la RLS'
                    WHEN NOT pg_has_role(r.oid, ?::name, 'MEMBER') THEN 'pas membre de ' || ?::text
                END FROM (SELECT 1) x LEFT JOIN pg_roles r ON r.rolname = ?::name""", groupe, groupe, role);
        if (erreur != null) {
            throw new IllegalStateException("Rôle de connexion " + role + " refusé : " + erreur + " (voir DEPLOIEMENT.md)");
        }
    }

    private static boolean vrai(Connection c, String sql, String... params) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) ps.setString(i + 1, params[i]);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getBoolean(1);
            }
        }
    }

    private static String texte(Connection c, String sql, String... params) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) ps.setString(i + 1, params[i]);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }
}
