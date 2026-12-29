package com.roamcattery.blog.theme;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ThemeCatalog {

    public static final String DEFAULT_ID = "classic";

    private static final List<ThemeDefinition> THEMES = List.of(
            new ThemeDefinition("classic", "经典文档", "单栏居中的文档式阅读体验，克制耐看。",
                    "单栏居中 · 衬线标题 · 蓝灰点缀", List.of("#f8f7f4", "#ffffff", "#1f2933", "#3b6ea5")),
            new ThemeDefinition("sidebar-left", "左侧目录", "左侧固定目录树，右侧专注阅读与列表。",
                    "左侧固定目录 · 清爽青色", List.of("#f4fbfa", "#ffffff", "#0f766e", "#134e4a")),
            new ThemeDefinition("sidebar-right", "右侧索引", "文章内容在左，目录索引在右，暖色调阅读。",
                    "右侧索引栏 · 暖米色与橙色", List.of("#fbf7ef", "#ffffff", "#b45309", "#7c2d12")),
            new ThemeDefinition("gallery", "卡片画廊", "首页双列卡片网格，像逛画廊一样浏览文章。",
                    "双列卡片网格 · 紫粉渐变", List.of("#faf5ff", "#ffffff", "#7c3aed", "#ec4899")),
            new ThemeDefinition("magazine", "杂志封面", "宽屏通栏封面与编辑精选，杂志式视觉编排。",
                    "通栏封面 · 米白与砖红衬线", List.of("#f5f0e6", "#fffdf8", "#9a3412", "#1c1917")),
            new ThemeDefinition("timeline", "时间轴", "按时间线节点排列文章，回顾更直观。",
                    "左侧时间轴节点 · 绿色系", List.of("#f3faf5", "#ffffff", "#15803d", "#14532d")),
            new ThemeDefinition("terminal", "终端", "黑底荧光绿、等宽字体与命令行风格的极客主题。",
                    "命令行布局 · 黑底荧光绿等宽字", List.of("#050807", "#0b1210", "#22c55e", "#86efac")),
            new ThemeDefinition("midnight", "暗夜极简", "深蓝黑底、浅色文字的安静夜间阅读主题。",
                    "暗色单栏 · 深蓝黑与柔蓝", List.of("#0b1220", "#111827", "#e5e7eb", "#60a5fa")),
            new ThemeDefinition("newspaper", "复古报纸", "米黄纸张、衬线栏线的旧报纸阅读质感。",
                    "报纸编排 · 米黄纸张与深棕", List.of("#efe6d0", "#f6eedb", "#2f2a24", "#8b5e34")),
            new ThemeDefinition("minimal", "极简留白", "纯白无卡片、细线分隔与大面积留白。",
                    "极简留白 · 黑白灰与细线", List.of("#ffffff", "#fafafa", "#111111", "#9ca3af"))
    );

    private static final Map<String, ThemeDefinition> BY_ID = new LinkedHashMap<>();

    static {
        for (ThemeDefinition theme : THEMES) {
            BY_ID.put(theme.getId(), theme);
        }
    }

    private ThemeCatalog() {
    }

    public static List<ThemeDefinition> all() {
        return THEMES;
    }

    public static ThemeDefinition find(String id) {
        return id == null ? null : BY_ID.get(id);
    }

    public static boolean isValid(String id) {
        return find(id) != null;
    }

    public static ThemeDefinition orClassic(String id) {
        ThemeDefinition theme = find(id);
        return theme == null ? BY_ID.get(DEFAULT_ID) : theme;
    }
}
