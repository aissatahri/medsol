package com.medsol.support;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/**
 * Tests seulement : connexion du propriétaire du schéma (non soumise à la RLS) pour préparer et vérifier les données.
 * L'application, elle, n'a plus cette connexion.
 */
@Configuration
public class ProprietaireTestConfig {

    @Bean
    @Qualifier("proprietaire")
    JdbcTemplate proprietaireJdbc(@Value("${medsol.db.url}") String url,
                                  @Value("${medsol.db.user}") String user,
                                  @Value("${medsol.db.password}") String password) {
        return new JdbcTemplate(new SingleConnectionDataSource(url, user, password, true));
    }
}
