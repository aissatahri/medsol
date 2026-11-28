package com.medsol.config;

import com.medsol.tenant.TenantDataSource;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;

/**
 * Deux pools, deux rôles de connexion sans BYPASSRLS : jamais le propriétaire du schéma (réservé à Flyway).
 * Les rôles sont vérifiés au démarrage par RolesConnexion.
 */
@Configuration
public class DataSourceConfig {

    /** Connexions des cabinets : rôle medsol_app (RLS), chacune porte le cabinet courant. */
    @Bean
    @Primary
    public DataSource dataSource(@Value("${medsol.db.url}") String url,
                                 @Value("${medsol.db.app-user}") String user,
                                 @Value("${medsol.db.app-password}") String password) {
        return new TenantDataSource(pool("medsol", url, user, exiger(password, "MEDSOL_DB_APP_PASSWORD"), 10));
    }

    /** JdbcTemplate de l'application (cabinets, RLS) : déclaré ici car le second ci-dessous désactive celui de Spring Boot. */
    @Bean
    @Primary
    public JdbcTemplate jdbcTemplate(DataSource dataSource) {
        return new JdbcTemplate(dataSource);
    }

    /**
     * Espace administrateur, tâches planifiées, réservation publique, jetons : rôle medsol_plateforme, dans un pool
     * séparé. Il ne voit que les tables et colonnes que lui ouvre la migration V25.
     */
    @Bean
    @Qualifier("plateforme")
    public JdbcTemplate plateformeJdbc(@Value("${medsol.db.url}") String url,
                                       @Value("${medsol.db.plateforme-user}") String user,
                                       @Value("${medsol.db.plateforme-password}") String password) {
        return new JdbcTemplate(pool("medsol-plateforme", url, user, exiger(password, "MEDSOL_DB_PLATEFORME_PASSWORD"), 2));
    }

    static String exiger(String motDePasse, String variable) {
        if (motDePasse == null || motDePasse.isBlank()) {
            throw new IllegalStateException(variable + " manquant : mot de passe du rôle de connexion (voir DEPLOIEMENT.md)");
        }
        return motDePasse;
    }

    /** Pool ouvert à la première connexion, donc après les migrations (qui créent les rôles en développement). */
    private static HikariDataSource pool(String nom, String url, String user, String password, int taille) {
        HikariDataSource ds = new HikariDataSource();
        ds.setJdbcUrl(url);
        ds.setUsername(user);
        ds.setPassword(password);
        ds.setMaximumPoolSize(taille);
        ds.setPoolName(nom);
        return ds;
    }
}
