package com.roamcattery.blog.theme;

import com.roamcattery.blog.post.SettingService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Service
public class ThemeService {

    public static final String SETTING_KEY = "theme";

    private final SettingService settingService;
    private final boolean allowPreviewOverride;

    public ThemeService(SettingService settingService,
                        @Value("${blog.preview-theme-override:false}") boolean allowPreviewOverride) {
        this.settingService = settingService;
        this.allowPreviewOverride = allowPreviewOverride;
    }

    public ThemeDefinition siteTheme() {
        if (allowPreviewOverride) {
            if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
                HttpServletRequest request = attributes.getRequest();
                String override = request.getParameter("previewTheme");
                if (ThemeCatalog.isValid(override)) {
                    return ThemeCatalog.find(override);
                }
            }
        }
        return ThemeCatalog.orClassic(settingService.get(SETTING_KEY));
    }

    public String indexTemplate() {
        return siteTheme().getIndexTemplate();
    }

    public String postTemplate() {
        return siteTheme().getPostTemplate();
    }

    public String listTemplate() {
        return siteTheme().getListTemplate();
    }

    public void setSiteTheme(String themeId) {
        if (!ThemeCatalog.isValid(themeId)) {
            throw new IllegalArgumentException("未知主题");
        }
        settingService.put(SETTING_KEY, themeId);
    }
}
