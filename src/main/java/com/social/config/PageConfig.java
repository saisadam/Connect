package com.social.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Short addresses for the policy pages, for example /privacy-policy (vercel.json does this on Vercel). */
@Configuration
public class PageConfig implements WebMvcConfigurer {
    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        for (String page : new String[]{"privacy-policy", "terms", "community-guidelines", "contact", "delete-account"}) {
            registry.addViewController("/" + page).setViewName("forward:/" + page + ".html");
        }
    }
}
