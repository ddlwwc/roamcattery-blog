package com.roamcattery.blog.post;

import com.baomidou.mybatisplus.core.metadata.IPage;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class DirectoryController {

    private final DirectoryService directoryService;
    private final PostService postService;
    private final TagService tagService;
    private final int pageSize;

    public DirectoryController(DirectoryService directoryService, PostService postService,
                               TagService tagService,
                               @Value("${blog.page-size:12}") int pageSize) {
        this.directoryService = directoryService;
        this.postService = postService;
        this.tagService = tagService;
        this.pageSize = pageSize;
    }

    @GetMapping("/admin/directories")
    public String directories(@RequestParam(required = false) String dir,
                              @RequestParam(required = false) String q,
                              @RequestParam(defaultValue = "1") long page,
                              Model model) {
        boolean filterDir = dir != null;
        String selectedDir = null;
        if (filterDir) {
            try {
                selectedDir = directoryService.normalize(dir);
            } catch (IllegalArgumentException e) {
                selectedDir = "";
            }
        }
        String keyword = q == null ? "" : q.trim();
        IPage<Post> result = postService.pageAdmin(Math.max(1, page), pageSize,
                selectedDir == null ? "" : selectedDir, filterDir, keyword);
        tagService.fillTags(result.getRecords());
        model.addAttribute("page", result);
        model.addAttribute("q", keyword);
        model.addAttribute("filterDir", filterDir);
        model.addAttribute("selectedDir", selectedDir);
        model.addAttribute("directories", directoryService.adminTree());
        model.addAttribute("allPaths", directoryService.allPaths());
        model.addAttribute("rootPostCount", directoryService.rootPostCount());
        return "admin/directories";
    }

    @PostMapping("/admin/directories/create")
    public String create(@RequestParam(required = false) String path, RedirectAttributes redirect) {
        try {
            String created = directoryService.create(path);
            redirect.addFlashAttribute("msg", "目录已创建：" + created);
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("errors", List.of(e.getMessage()));
        }
        return "redirect:/admin/directories";
    }

    @PostMapping("/admin/directories/rename")
    public String rename(@RequestParam(required = false) String path,
                         @RequestParam(required = false) String newPath,
                         RedirectAttributes redirect) {
        try {
            directoryService.rename(path, newPath);
            redirect.addFlashAttribute("msg", "目录已重命名：" + newPath);
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("errors", List.of(e.getMessage()));
        }
        return "redirect:/admin/directories";
    }

    @PostMapping("/admin/directories/delete")
    public String delete(@RequestParam(required = false) String path, RedirectAttributes redirect) {
        try {
            directoryService.delete(path);
            redirect.addFlashAttribute("msg", "目录已删除：" + path);
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("errors", List.of(e.getMessage()));
        }
        return "redirect:/admin/directories";
    }

    @PostMapping("/admin/posts/move")
    public String move(@RequestParam(value = "postIds", required = false) List<Long> postIds,
                       @RequestParam(required = false) String targetDir,
                       @RequestParam(required = false) String redirect,
                       RedirectAttributes flash) {
        try {
            DirectoryService.MoveResult result = directoryService.movePosts(postIds, targetDir);
            String target = directoryService.normalize(targetDir);
            flash.addFlashAttribute("msg", "已移动 " + result.moved() + " 篇文章到"
                    + (target.isEmpty() ? "未分类" : " " + target)
                    + (result.failed() > 0 ? "，失败 " + result.failed() + " 篇" : ""));
        } catch (IllegalArgumentException e) {
            flash.addFlashAttribute("errors", List.of(e.getMessage()));
        }
        return "redirect:" + RedirectUtils.safeLocal(redirect, "/admin/directories");
    }
}
