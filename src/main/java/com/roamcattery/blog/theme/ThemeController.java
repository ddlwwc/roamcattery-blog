package com.roamcattery.blog.theme;

import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class ThemeController {

    private final ThemeService themeService;

    public ThemeController(ThemeService themeService) {
        this.themeService = themeService;
    }

    @GetMapping("/themes")
    public String themeGallery() {
        return "themes";
    }

    @PostMapping("/theme")
    public String switchTheme(@RequestParam(required = false) String theme,
                              @RequestParam(required = false, defaultValue = "/") String redirect,
                              HttpServletResponse response) {
        String target = safeRedirect(redirect);
        if (theme == null || theme.isBlank()) {
            response.addHeader(HttpHeaders.SET_COOKIE, themeService.clearThemeCookie());
            return "redirect:" + target;
        }
        if (!ThemeCatalog.isValid(theme)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "未知主题");
        }
        response.addHeader(HttpHeaders.SET_COOKIE, themeService.themeCookie(theme));
        return "redirect:" + target;
    }

    @GetMapping("/admin/themes")
    public String adminThemes() {
        return "admin/themes";
    }

    @PostMapping("/admin/themes")
    public String setDefaultTheme(@RequestParam(required = false) String theme,
                                  RedirectAttributes redirect) {
        try {
            themeService.setDefaultTheme(theme);
            ThemeDefinition definition = ThemeCatalog.find(theme);
            redirect.addFlashAttribute("msg", "默认主题已设为：" + (definition == null ? theme : definition.getName()));
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("errors", List.of("无效的主题，默认主题未修改"));
        }
        return "redirect:/admin/themes";
    }

    static String safeRedirect(String redirect) {
        if (redirect == null) {
            return "/";
        }
        String value = redirect.trim();
        if (!value.startsWith("/") || value.startsWith("//")
                || value.contains("\r") || value.contains("\n")) {
            return "/";
        }
        return value;
    }
}
