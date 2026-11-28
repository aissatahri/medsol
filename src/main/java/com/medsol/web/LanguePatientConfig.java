package com.medsol.web;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.i18n.LocaleChangeInterceptor;

/** Pages patients : « ?langue=ar » change la langue (cookie des pages patients, voir ChoixLangue). */
@Configuration
public class LanguePatientConfig implements WebMvcConfigurer {

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        LocaleChangeInterceptor i = new LocaleChangeInterceptor();
        i.setParamName("langue");
        i.setIgnoreInvalidLocale(true);
        registry.addInterceptor(i).addPathPatterns("/r/**");
    }
}
