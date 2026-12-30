package com.roamcattery.blog.post;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class MediaLibraryController {

    private static final int PAGE_SIZE = 24;
    private static final Pattern MEDIA_URL = Pattern.compile(
            "/media/(\\d{4}/\\d{2}/[a-f0-9-]{36}\\.(?:jpg|jpeg|png|webp|gif))");

    private final FileStorageService storage;
    private final PostService postService;

    public MediaLibraryController(FileStorageService storage, PostService postService) {
        this.storage = storage;
        this.postService = postService;
    }

    @GetMapping("/admin/media")
    public String media(@RequestParam(defaultValue = "1") long page, Model model) {
        List<MediaImage> images = storage.listImages();
        List<String> contents = postService.allMarkdownContents();
        Map<String, Integer> referenceCounts = referenceCounts(contents);
        for (MediaImage image : images) {
            image.setReferenceCount(referenceCounts.getOrDefault(image.getRelativePath(), 0));
        }
        int total = images.size();
        int totalPages = Math.max(1, (total + PAGE_SIZE - 1) / PAGE_SIZE);
        long current = Math.min(Math.max(1, page), totalPages);
        int from = (int) Math.min((long) total, (current - 1) * PAGE_SIZE);
        int to = Math.min(total, from + PAGE_SIZE);
        model.addAttribute("images", images.subList(from, to));
        model.addAttribute("currentPage", current);
        model.addAttribute("totalPages", totalPages);
        model.addAttribute("totalImages", total);
        return "admin/media";
    }

    @PostMapping("/admin/media/delete")
    public String delete(@RequestParam(value = "paths", required = false) List<String> paths,
                         RedirectAttributes redirect) {
        if (paths == null || paths.isEmpty()) {
            redirect.addFlashAttribute("errors", List.of("请先选择要删除的图片"));
            return "redirect:/admin/media";
        }
        List<String> contents = postService.allMarkdownContents();
        Map<String, Integer> referenceCounts = referenceCounts(contents);
        int deleted = 0;
        int referenced = 0;
        int invalid = 0;
        List<String> details = new ArrayList<>();
        for (String path : paths) {
            if (!FileStorageService.isValidMediaPath(path)) {
                invalid++;
                continue;
            }
            int refs = referenceCounts.getOrDefault(path, 0);
            if (refs > 0) {
                referenced++;
                details.add(path + "：被 " + refs + " 篇文章引用，已跳过");
                continue;
            }
            if (storage.deleteImage(path)) {
                deleted++;
            } else {
                invalid++;
            }
        }
        String msg = "已删除 " + deleted + " 张图片"
                + (referenced > 0 ? "，被引用跳过 " + referenced + " 张" : "")
                + (invalid > 0 ? "，无效或不存在 " + invalid + " 个" : "");
        redirect.addFlashAttribute("msg", msg);
        if (!details.isEmpty()) {
            redirect.addFlashAttribute("errors", details);
        }
        return "redirect:/admin/media";
    }

    private static Map<String, Integer> referenceCounts(List<String> contents) {
        Map<String, Integer> counts = new HashMap<>();
        for (String content : contents) {
            if (content == null || content.isEmpty() || !content.contains("/media/")) {
                continue;
            }
            Matcher matcher = MEDIA_URL.matcher(content);
            Map<String, Boolean> seenInPost = new HashMap<>();
            while (matcher.find()) {
                String path = matcher.group(1);
                if (seenInPost.putIfAbsent(path, Boolean.TRUE) == null) {
                    counts.merge(path, 1, Integer::sum);
                }
            }
        }
        return counts;
    }
}
