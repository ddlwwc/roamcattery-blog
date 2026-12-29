package com.roamcattery.blog.theme;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

@ControllerAdvice
public class ThemeModelAdvice {

    private final ThemeService themeService;

    public ThemeModelAdvice(ThemeService themeService) {
        this.themeService = themeService;
    }

    @ModelAttribute
    public void addThemeAttributes(HttpServletRequest request, Model model) {
        ThemeDefinition siteTheme = themeService.siteTheme();
        model.addAttribute("themes", ThemeCatalog.all());
        model.addAttribute("activeTheme", siteTheme);
        model.addAttribute("siteTheme", siteTheme);

        String uri = request.getRequestURI();
        String query = request.getQueryString();
        String currentUrl = "/error".equals(uri) ? "/" : uri + (query == null || query.isBlank() ? "" : "?" + query);
        model.addAttribute("currentUrl", currentUrl);
    }
}
