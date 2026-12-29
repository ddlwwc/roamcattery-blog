package com.roamcattery.blog.theme;

import com.roamcattery.blog.post.SettingService;
import org.springframework.stereotype.Service;

@Service
public class ThemeService {

    public static final String SETTING_KEY = "theme";

    private final SettingService settingService;

    public ThemeService(SettingService settingService) {
        this.settingService = settingService;
    }

    public ThemeDefinition siteTheme() {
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
