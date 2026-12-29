package com.roamcattery.blog.post;

import com.roamcattery.blog.render.ArticleRender;
import com.roamcattery.blog.render.MarkdownRenderer;
import com.roamcattery.blog.site.SeoService;
import com.roamcattery.blog.site.SiteUrlService;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.ui.Model;

@Service
public class PostViewService {

    private final PostService postService;
    private final TagService tagService;
    private final MarkdownRenderer markdownRenderer;
    private final FileStorageService fileStorageService;
    private final SiteUrlService siteUrlService;
    private final SeoService seoService;

    public PostViewService(PostService postService, TagService tagService,
                           MarkdownRenderer markdownRenderer, FileStorageService fileStorageService,
                           SiteUrlService siteUrlService, SeoService seoService) {
        this.postService = postService;
        this.tagService = tagService;
        this.markdownRenderer = markdownRenderer;
        this.fileStorageService = fileStorageService;
        this.siteUrlService = siteUrlService;
        this.seoService = seoService;
    }

    public void fillPublic(Model model, Post post) {
        fillBase(model, post);
        String canonicalUrl = siteUrlService.url("/posts/" + post.getId());
        model.addAttribute("canonicalUrl", canonicalUrl);
        model.addAttribute("ogTitle", post.getTitle());
        model.addAttribute("ogType", "article");
        model.addAttribute("articlePublishedTime", seoService.iso(post.getPublishedAt()));
        model.addAttribute("articleModifiedTime", seoService.iso(
                post.getUpdatedAt() != null ? post.getUpdatedAt() : post.getPublishedAt()));
        model.addAttribute("jsonLd", seoService.jsonLd(post, canonicalUrl));
    }

    public void fillPreview(Model model, Post post) {
        fillBase(model, post);
        model.addAttribute("metaRobots", "noindex,nofollow");
        model.addAttribute("previewMode", true);
    }

    private void fillBase(Model model, Post post) {
        if (post.isPdf()) {
            post.setFileSizeText(fileStorageService.sizeText(post.getFilePath()));
        }
        tagService.fillTags(List.of(post));
        ArticleRender rendered = markdownRenderer.renderArticle(post.getContentMd());
        PostService.Adjacent adjacent = postService.adjacentPublished(post);
        List<Post> related = postService.relatedPublished(post);
        tagService.fillTags(related);
        model.addAttribute("post", post);
        model.addAttribute("html", rendered.getHtml());
        model.addAttribute("toc", rendered.getToc().size() >= 2 ? rendered.getToc() : List.of());
        model.addAttribute("prevPost", adjacent.prev());
        model.addAttribute("nextPost", adjacent.next());
        model.addAttribute("relatedPosts", related);
        model.addAttribute("metaDescription", seoService.description(post));
    }
}
