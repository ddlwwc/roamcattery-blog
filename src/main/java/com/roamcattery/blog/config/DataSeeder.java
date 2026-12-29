package com.roamcattery.blog.config;

import com.roamcattery.blog.post.Post;
import com.roamcattery.blog.post.PostService;
import java.time.LocalDateTime;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "blog.seed-demo", havingValue = "true", matchIfMissing = true)
public class DataSeeder implements ApplicationRunner {

    private final PostService postService;

    public DataSeeder(PostService postService) {
        this.postService = postService;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (postService.count() > 0) {
            return;
        }
        LocalDateTime now = LocalDateTime.now().withSecond(0).withNano(0);

        Post welcome = new Post();
        welcome.setTitle("欢迎来到 Roamcattery 博客");
        welcome.setSummary("第一篇示例文章，介绍一下这个博客和后台的用法。");
        welcome.setPublishedAt(now);
        welcome.setContentMd("""
                # 欢迎来到 Roamcattery

                这是博客的第一篇示例文章，由应用首次启动时自动写入。删除它即可开始你自己的写作。

                ## 如何管理文章

                - 访问 `/admin` 进入后台
                - 默认口令是 `admin123`，可通过环境变量 `BLOG_ADMIN_PASSWORD` 修改
                - 支持 **新建、编辑、删除**，以及将文章保存为草稿

                ## Markdown 支持

                正文使用 Markdown 编写，支持标题、列表、代码块、表格、删除线和链接：

                | 语法 | 效果 |
                | ---- | ---- |
                | `**粗体**` | **粗体** |
                | `~~删除~~` | ~~删除~~ |

                ```sql
                SELECT id, title FROM post ORDER BY published_at DESC;
                ```
                """);
        postService.save(welcome);

        Post demo = new Post();
        demo.setTitle("Markdown 语法速查");
        demo.setSummary("写文章时常用的 Markdown 写法。");
        demo.setPublishedAt(now.minusDays(1));
        demo.setContentMd("""
                ## 标题

                用 `#` 到 `######` 表示不同级别的标题。

                ## 列表与引用

                1. 有序列表
                2. 第二项

                > 这是一段引用。

                ## 代码

                行内代码：`System.out.println("Hello, World!");`

                ```java
                public record Greeting(String message) {}
                ```

                ## 链接与图片

                [CommonMark](https://commonmark.org) 是 Markdown 的标准规范。

                ## 表格

                | 功能 | 支持 |
                | ---- | ---- |
                | 表格 | 是 |
                | 删除线 | 是 |
                | 自动链接 | https://example.com |
                """);
        postService.save(demo);
    }
}
