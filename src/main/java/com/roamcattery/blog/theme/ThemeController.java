package com.roamcattery.blog.theme;

import java.util.List;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class ThemeController {

    private final ThemeService themeService;

    public ThemeController(ThemeService themeService) {
        this.themeService = themeService;
    }

    @GetMapping("/admin/themes")
    public String adminThemes() {
        return "admin/themes";
    }

    @PostMapping("/admin/themes")
    public String setDefaultTheme(@RequestParam(required = false) String theme,
                                  RedirectAttributes redirect) {
        try {
            themeService.setSiteTheme(theme);
            ThemeDefinition definition = ThemeCatalog.find(theme);
            redirect.addFlashAttribute("msg", "站点主题已设为：" + (definition == null ? theme : definition.getName()));
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("errors", List.of("无效的主题，站点主题未修改"));
        }
        return "redirect:/admin/themes";
    }
}
