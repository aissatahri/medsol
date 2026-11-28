package com.medsol.web;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Aucune clé ne manque dans une langue. Anglais et espagnol : exactement les clés du français (toute l'interface).
 * Arabe : les pages patients seulement (prise de rendez-vous en ligne et ses e-mails), le cabinet restant en français.
 */
class MessagesTest {

    /** Clés arabes obligatoires hors gabarit : messages d'erreur du formulaire, e-mails et WhatsApp, noms des langues. */
    private static final Pattern PATIENTS = Pattern.compile("res\\.(error|mail|wa)\\..+|lang\\..+");
    private static final Pattern PARAMETRE = Pattern.compile("\\{\\d+}");

    private static Properties charger(String fichier) throws IOException {
        Properties p = new Properties();
        try (InputStream in = MessagesTest.class.getResourceAsStream("/" + fichier)) {
            assertThat(in).as(fichier).isNotNull();
            p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        return p;
    }

    private static Set<String> parametres(String valeur) {
        Set<String> r = new TreeSet<>();
        Matcher m = PARAMETRE.matcher(valeur);
        while (m.find()) r.add(m.group());
        return r;
    }

    @Test
    void englishAndSpanishHaveEveryFrenchKey() throws IOException {
        Properties fr = charger("messages.properties");
        for (String langue : new String[]{"en", "es"}) {
            Properties p = charger("messages_" + langue + ".properties");
            assertThat(p.stringPropertyNames()).as("clés manquantes en " + langue).containsAll(fr.stringPropertyNames());
            assertThat(fr.stringPropertyNames()).as("clés en " + langue + " absentes du français").containsAll(p.stringPropertyNames());
            for (String cle : fr.stringPropertyNames()) {
                assertThat(p.getProperty(cle)).as(langue + " : " + cle).isNotBlank();
                assertThat(parametres(p.getProperty(cle))).as("paramètres {n} de " + cle + " en " + langue).isEqualTo(parametres(fr.getProperty(cle)));
            }
        }
    }

    @Test
    void arabicHasEveryKeyOfThePatientPages() throws IOException {
        Properties fr = charger("messages.properties");
        Properties ar = charger("messages_ar.properties");
        Set<String> exigees = new TreeSet<>();
        String gabarit;
        try (InputStream in = MessagesTest.class.getResourceAsStream("/templates/reservation/public.html")) {
            gabarit = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        Matcher m = Pattern.compile("#\\{([\\w.]+)").matcher(gabarit);
        while (m.find()) exigees.add(m.group(1));
        for (String cle : fr.stringPropertyNames()) if (PATIENTS.matcher(cle).matches()) exigees.add(cle);
        assertThat(exigees).contains("res.title", "res.consent", "res.mail.accepted.body", "res.error.phone", "lang.ar");

        assertThat(fr.stringPropertyNames()).as("clés du gabarit absentes du français").containsAll(exigees);
        assertThat(ar.stringPropertyNames()).as("clés manquantes en arabe").containsAll(exigees);
        assertThat(fr.stringPropertyNames()).as("clés arabes absentes du français").containsAll(ar.stringPropertyNames());
        for (String cle : ar.stringPropertyNames()) {
            assertThat(parametres(ar.getProperty(cle))).as("paramètres {n} de " + cle + " en arabe").isEqualTo(parametres(fr.getProperty(cle)));
            if (!cle.startsWith("lang.") || cle.equals("lang.ar")) {
                assertThat(ar.getProperty(cle)).as("texte arabe pour " + cle).containsPattern("[\\u0600-\\u06FF]");
            }
        }
    }
}
