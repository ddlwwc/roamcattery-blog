package com.roamcattery.blog.theme;

import com.roamcattery.blog.site.SiteUrlService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

@ControllerAdvice
public class ThemeModelAdvice {

    private final ThemeService themeService;
    private final SiteUrlService siteUrlService;

    public ThemeModelAdvice(ThemeService themeService, SiteUrlService siteUrlService) {
        this.themeService = themeService;
        this.siteUrlService = siteUrlService;
    }

    @ModelAttribute
    public void addThemeAttributes(HttpServletRequest request, Model model) {
        ThemeDefinition siteTheme = themeService.siteTheme();
        model.addAttribute("themes", ThemeCatalog.all());
        model.addAttribute("activeTheme", siteTheme);
        model.addAttribute("siteTheme", siteTheme);
        model.addAttribute("siteUrl", siteUrlService.baseUrl());
        model.addAttribute("metaDescription", "Roamcattery：记录技术、生活与猫的一些笔记。");

        String uri = request.getRequestURI();
        String query = request.getQueryString();
        String currentUrl = "/error".equals(uri) ? "/" : uri + (query == null || query.isBlank() ? "" : "?" + query);
        model.addAttribute("currentUrl", currentUrl);
    }
}
