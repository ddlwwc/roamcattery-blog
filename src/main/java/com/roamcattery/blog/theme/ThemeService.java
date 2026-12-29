package com.roamcattery.blog.theme;

import com.roamcattery.blog.post.SettingService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Service;

@Service
public class ThemeService {

    public static final String COOKIE_NAME = "blog_theme";
    public static final String SETTING_KEY = "theme";
    private static final Duration COOKIE_MAX_AGE = Duration.ofDays(365);

    private final SettingService settingService;

    public ThemeService(SettingService settingService) {
        this.settingService = settingService;
    }

    public ThemeDefinition defaultTheme() {
        return ThemeCatalog.orClassic(settingService.get(SETTING_KEY));
    }

    public String visitorThemeId(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return "";
        }
        for (Cookie cookie : cookies) {
            if (COOKIE_NAME.equals(cookie.getName())) {
                return ThemeCatalog.isValid(cookie.getValue()) ? cookie.getValue() : "";
            }
        }
        return "";
    }

    public ThemeDefinition activeTheme(HttpServletRequest request) {
        String visitorThemeId = visitorThemeId(request);
        return visitorThemeId.isBlank() ? defaultTheme() : ThemeCatalog.orClassic(visitorThemeId);
    }

    public String indexTemplate(HttpServletRequest request) {
        return activeTheme(request).getIndexTemplate();
    }

    public String postTemplate(HttpServletRequest request) {
        return activeTheme(request).getPostTemplate();
    }

    public void setDefaultTheme(String themeId) {
        if (!ThemeCatalog.isValid(themeId)) {
            throw new IllegalArgumentException("未知主题");
        }
        settingService.put(SETTING_KEY, themeId);
    }

    public String themeCookie(String themeId) {
        return ResponseCookie.from(COOKIE_NAME, themeId)
                .path("/")
                .maxAge(COOKIE_MAX_AGE)
                .httpOnly(true)
                .sameSite("Lax")
                .build()
                .toString();
    }

    public String clearThemeCookie() {
        return ResponseCookie.from(COOKIE_NAME, "")
                .path("/")
                .maxAge(Duration.ZERO)
                .httpOnly(true)
                .sameSite("Lax")
                .build()
                .toString();
    }
}
