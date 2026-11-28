package com.medsol.config;

import com.medsol.cabinet.RegistrationService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * Les données de démonstration (mots de passe connus) ne sont jamais chargées en production : seulement avec le
 * profil « dev » ou « demo », et medsol.demo=true. Le profil de production (« prod », Dockerfile, installer.sh) les exclut.
 */
class DemoDataProfilTest {

    private final ApplicationContextRunner contexte = new ApplicationContextRunner()
            .withUserConfiguration(DemoData.class)
            .withBean(RegistrationService.class, () -> mock(RegistrationService.class))
            .withBean(JdbcTemplate.class, () -> mock(JdbcTemplate.class))
            .withBean(PasswordEncoder.class, () -> mock(PasswordEncoder.class));

    @Test
    void neverLoadedWithTheProductionProfileEvenIfAskedFor() {
        contexte.withPropertyValues("spring.profiles.active=prod", "medsol.demo=true")
                .run(c -> assertThat(c).doesNotHaveBean(DemoData.class));
        // sans profil non plus
        contexte.withPropertyValues("medsol.demo=true")
                .run(c -> assertThat(c).doesNotHaveBean(DemoData.class));
    }

    @Test
    void loadedOnlyWithTheDevOrDemoProfileAndTheSwitchOn() {
        contexte.withPropertyValues("spring.profiles.active=dev", "medsol.demo=true")
                .run(c -> assertThat(c).hasSingleBean(DemoData.class));
        contexte.withPropertyValues("spring.profiles.active=prod,demo", "medsol.demo=true")
                .run(c -> assertThat(c).hasSingleBean(DemoData.class));
        contexte.withPropertyValues("spring.profiles.active=dev", "medsol.demo=false")
                .run(c -> assertThat(c).doesNotHaveBean(DemoData.class));
    }

    @Test
    void theProductionImageUsesTheProdProfileOnly() throws Exception {
        String dockerfile = java.nio.file.Files.readString(java.nio.file.Path.of("Dockerfile"));
        assertThat(dockerfile).contains("SPRING_PROFILES_ACTIVE=prod ").doesNotContain("demo");
        String installation = java.nio.file.Files.readString(java.nio.file.Path.of("deploiement/serveur/installer.sh"));
        assertThat(installation).contains("PROFILS=prod\n").contains("SPRING_PROFILES_ACTIVE=$PROFILS");
    }
}
