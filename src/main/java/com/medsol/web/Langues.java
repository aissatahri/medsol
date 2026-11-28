package com.medsol.web;

import java.util.List;

/**
 * Langues de l'interface (fichiers messages*.properties). Une langue inconnue retombe sur le français.
 * Le cabinet travaille en français (ou anglais, espagnol) ; l'arabe ne sert qu'aux pages publiques des patients
 * (prise de rendez-vous en ligne, sous /r/) et aux e-mails qui en découlent.
 */
public final class Langues {

    public static final List<String> SUPPORTEES = List.of("fr", "en", "es");

    /** Pages des patients : les langues du cabinet, plus l'arabe. */
    public static final List<String> PATIENTS = List.of("fr", "ar", "en", "es");

    private Langues() {}

    public static boolean supportee(String code) { return code != null && SUPPORTEES.contains(code); }

    public static String ou_francais(String code) { return supportee(code) ? code : "fr"; }

    /** Langue d'une page ou d'un e-mail patient (arabe compris). */
    public static String patient_ou_francais(String code) { return code != null && PATIENTS.contains(code) ? code : "fr"; }

    /** Locale d'une page ou d'un e-mail patient : l'arabe du Maroc pour les dates (ماي، يوليوز، غشت…). */
    public static java.util.Locale locale_patient(String code) {
        String c = patient_ou_francais(code);
        return java.util.Locale.forLanguageTag("ar".equals(c) ? "ar-MA" : c);
    }

    /** Sens d'écriture : « rtl » pour l'arabe. */
    public static String sens(String code) { return "ar".equals(code) ? "rtl" : "ltr"; }
}
