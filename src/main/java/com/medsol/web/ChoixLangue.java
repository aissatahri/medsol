package com.medsol.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.i18n.CookieLocaleResolver;

import java.util.Locale;

/**
 * Langue de la page, gardée dans un cookie. Deux cookies séparés : celui du cabinet (fr, en, es) et celui des pages
 * patients sous /r/ (arabe en plus). Un patient qui choisit l'arabe ne change donc pas la langue du cabinet, et
 * l'arabe n'apparaît jamais dans l'interface du cabinet.
 */
public class ChoixLangue implements LocaleResolver {

    private final CookieLocaleResolver cabinet = new CookieLocaleResolver("medsol-lang");
    private final CookieLocaleResolver patients = new CookieLocaleResolver("medsol-lang-patient");

    public ChoixLangue() {
        cabinet.setDefaultLocale(Locale.FRENCH);
        patients.setDefaultLocale(Locale.FRENCH);
    }

    /** Pages publiques de prise de rendez-vous. */
    public static boolean pagePatient(HttpServletRequest req) {
        return req.getRequestURI().startsWith(req.getContextPath() + "/r/");
    }

    @Override
    public Locale resolveLocale(HttpServletRequest req) {
        if (pagePatient(req)) return Langues.locale_patient(patients.resolveLocale(req).getLanguage());
        return Locale.forLanguageTag(Langues.ou_francais(cabinet.resolveLocale(req).getLanguage()));
    }

    @Override
    public void setLocale(HttpServletRequest req, HttpServletResponse res, Locale locale) {
        String code = locale == null ? null : locale.getLanguage();
        if (pagePatient(req)) {
            if (Langues.PATIENTS.contains(code)) patients.setLocale(req, res, locale);
        } else if (Langues.supportee(code)) {
            cabinet.setLocale(req, res, locale);
        }
    }
}
