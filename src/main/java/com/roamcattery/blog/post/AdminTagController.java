package com.roamcattery.blog.post;

import java.util.List;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class AdminTagController {

    private final TagService tagService;

    public AdminTagController(TagService tagService) {
        this.tagService = tagService;
    }

    @GetMapping("/admin/tags")
    public String tags(Model model) {
        model.addAttribute("tagCounts", tagService.adminCounts());
        return "admin/tags";
    }

    @PostMapping("/admin/tags/{id}/rename")
    public String rename(@PathVariable long id,
                         @RequestParam(required = false) String name,
                         RedirectAttributes redirect) {
        try {
            Tag tag = tagService.renameTag(id, name);
            redirect.addFlashAttribute("msg", "标签已重命名为：" + tag.getName());
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("errors", List.of(e.getMessage()));
        }
        return "redirect:/admin/tags";
    }

    @PostMapping("/admin/tags/{id}/delete")
    public String delete(@PathVariable long id, RedirectAttributes redirect) {
        try {
            tagService.deleteTag(id);
            redirect.addFlashAttribute("msg", "标签已删除，相关文章保留");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("errors", List.of(e.getMessage()));
        }
        return "redirect:/admin/tags";
    }

    @PostMapping("/admin/posts/tags/batch")
    public String batch(@RequestParam(value = "postIds", required = false) List<Long> postIds,
                        @RequestParam(required = false) String tagNames,
                        @RequestParam(required = false, defaultValue = "add") String operation,
                        @RequestParam(required = false) String redirect,
                        RedirectAttributes flash) {
        try {
            if ("remove".equals(operation)) {
                int changed = tagService.removeTags(postIds, tagNames);
                flash.addFlashAttribute("msg", "已从 " + (postIds == null ? 0 : postIds.size())
                        + " 篇文章移除标签，实际解除 " + changed + " 个关联");
            } else {
                int changed = tagService.addTags(postIds, tagNames);
                flash.addFlashAttribute("msg", "已为 " + (postIds == null ? 0 : postIds.size())
                        + " 篇文章添加标签，新增 " + changed + " 个关联");
            }
        } catch (IllegalArgumentException e) {
            flash.addFlashAttribute("errors", List.of(e.getMessage()));
        }
        return "redirect:" + RedirectUtils.safeLocal(redirect, "/admin");
    }
}
