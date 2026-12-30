# roamcattery-blog

基于 Java 25 + Spring Boot + MyBatis-Plus + MySQL 的个人博客。

## 技术栈

- Java 25
- Spring Boot 3.5.16
- Maven（含 Maven Wrapper：`./mvnw`）
- MyBatis-Plus 3.5.17（分页插件 `mybatis-plus-jsqlparser`）
- Thymeleaf 服务端渲染 + 原生 CSS
- MySQL 8（默认 `jdbc:mysql://127.0.0.1:3306/roamcattery_blog`，`root` / `123456`）
- commonmark 0.24.0（Markdown 渲染）

## 功能

- 首页文章预览（每套主题按自身视觉方向采用独立布局；每页 12 篇，仅展示已发布文章），带目录树/目录筛选与分页
- 文章详情页（Markdown 渲染为 HTML；PDF 文章在页面内嵌入浏览器 PDF 预览）
- 阅读辅助：自动目录（h2/h3，至少 2 个标题时显示）、上一篇/下一篇、相关文章、代码块一键复制、字数与预计阅读时长
- 订阅与发现：RSS 2.0 `/rss.xml`、Atom `/atom.xml`、`/sitemap.xml`、`/robots.txt`、canonical/Open Graph/Twitter 与 `BlogPosting` JSON-LD、归档页 `/archive`
- 图片与写作：编辑页上传图片并插入 Markdown（本地保存、`/media/...` 访问）、草稿预览 `/admin/posts/{id}/preview`、定时发布（Asia/Shanghai，到点自动发布并支持启动补发）
- 10 套主题：每套主题拥有独立的首页/文章页/结果页模板与独立样式，布局、配色、字体、卡片形态与文章预览方式各不相同；主题由管理端统一设置
- 搜索：公开站 `/search` 与后台文章列表搜索（多关键词 AND、忽略大小写、标题/摘要/正文/标签）
- 标签：多标签维护、后台批量打标、公开 `/tags` 与 `/tags/{标签}` 页面
- 目录管理：后台 `/admin/directories` 支持新建/重命名/删除空目录、拖拽与批量移动文章、修改文章目录
- 后台 `/admin`：口令登录（JWT Cookie，重启服务后仍保持登录）、新建/编辑/删除文章、草稿；所有管理页使用左侧分组导航（移动端收为抽屉菜单），登录页保持独立居中布局
- 回收站：文章删除改为软删除移入回收站（保留原状态与 PDF 文件），后台 `/admin/trash` 支持恢复、永久删除与清空；回收站文章不参与公开页面、搜索、订阅、sitemap 与 Gitee 同步
- 概览：登录后默认进入 `/admin/dashboard`，展示已发布/草稿/定时文章数量、标签与目录数量、最近更新 5 篇文章、最近一次同步状态和快捷入口
- 文章管理：支持全部/已发布/草稿/定时发布状态筛选（与搜索、分页联动），支持批量发布、转草稿与移入回收站
- 媒体库：`/admin/media` 分页展示已上传图片、缩略图、上传时间、大小、公开地址与引用文章数（含草稿/定时/回收站文章），支持复制地址与删除未被引用的图片
- 后台 `/admin/upload`：批量上传文章文件（`.md` / `.markdown` / `.txt` / `.pdf`）
- 后台 `/admin/sync`：Gitee OAuth 授权登录，配置仓库 / 分支 / 目录后拉取 Markdown 文章并增量同步，保留仓库目录结构
- 同步历史：每次手动同步的仓库/分支/目录、触发方式、状态、计数、失败明细与起止时间持久化保存，保留最近 50 条；`/admin/sync/history` 可查看历史并进入监控详情
- 自动同步：同步设置可选择关闭/每 1 小时/每 6 小时/每 24 小时（默认关闭），由后台调度器按间隔自动发起同步，与手动同步共用规则与并发限制
- 首次启动自动建表（`schema.sql`）并在空库时写入两篇示例文章

## 订阅、SEO 与归档

- RSS 2.0：`/rss.xml`；Atom 1.0：`/atom.xml`；均输出最新 20 篇已发布文章。Markdown 文章包含渲染后的全文 HTML（站内链接与图片转为站点规范地址），PDF 文章只包含摘要与原文链接；草稿与定时文章不会出现。
- 所有公开页面 `<head>` 包含 RSS/Atom 自动发现；首页、文章页、归档页与标签页输出 canonical，搜索页输出 `noindex`。
- 已发布文章页输出 Open Graph、Twitter 摘要卡片与 `BlogPosting` JSON-LD；无封面图时不输出 `og:image`。
- `/sitemap.xml` 包含首页、归档页、标签页和全部已发布文章；`/robots.txt` 禁止抓取 `/admin` 与 `/search` 并声明 sitemap 地址。
- `/archive` 按年份倒序、同一年内按月份倒序全量展示已发布文章（含 PDF），不翻页，使用当前站点主题样式。

## 阅读辅助、图片与定时发布

- 文章页自动为 Markdown 的 h2/h3 生成唯一锚点与目录（至少 2 个标题时显示）；桌面默认展开、手机折叠，10 套主题均适配；有侧栏目录位置的主题放在侧栏，其余主题放正文前。
- 文章底部展示按发布时间相邻的上一篇（更早）/下一篇（更晚）与最多 3 篇相关文章（同非空目录 2 分 + 每个共享标签 1 分，同分按发布日期倒序，无匹配不凑数）。
- 代码块提供本地原生 JavaScript 复制按钮（无语法高亮）；Markdown 文章展示字数与 300 字/分钟的预计阅读时长；PDF 文章展示“PDF 文档 · 文件大小”。
- 编辑页可上传 `jpg/jpeg/png/webp/gif` 图片（单张 ≤10MB，拒绝 SVG），保存到 `BLOG_UPLOAD_DIR/images/yyyy/MM/`，通过 `/media/{yyyy}/{MM}/{文件名}` 访问，并在正文光标处插入 Markdown。
- 管理员可通过 `/admin/posts/{id}/preview` 按当前站点主题预览任意已保存文章（草稿、定时、已发布），不改变文章状态，不公开。
- 发布方式支持立即发布、存为草稿、定时发布；定时时间按 `Asia/Shanghai` 解释且必须晚于当前时间；到点自动发布并把发布日期设为定时时间，服务启动时补发停机期间到期的文章。

## 主题切换

- 全站提供 10 套主题：
  - `classic`（经典文档）：象牙纸、墨黑与酒红，宋体/Georgia 衬线，书籍目录式编号列表，文章页窄版心与首字下沉；
  - `sidebar-left`（左侧目录）：冷灰蓝 + 电光蓝，左侧固定目录树与搜索，右侧紧凑双列卡片，现代文档站风格；
  - `sidebar-right`（右侧索引）：奶油底 + 赤陶橙，右栏作者卡/目录索引/标签云，左侧大日期文章条目；
  - `gallery`（卡片画廊）：深炭黑暗色作品集，三列瀑布流、CSS 渐变抽象封面与悬浮动效，深框白阅读面板；
  - `magazine`（杂志封面）：米白纸 + 牛津酒红，通栏封面大标题、非对称主推与特写网格、首字下沉与拉引文；
  - `timeline`（时间轴）：浅石色 + 森林绿，等宽日期与竖向时间线节点，桌面左右交错、手机单列，文章页左侧日期轨道；
  - `terminal`（终端）：深黑灰 + 霓虹青绿，全等宽字体，IDE 窗口标题栏/标签页、`ls -la` 文件表首页与代码编辑器风格文章页；
  - `midnight`（暗夜极简）：深蓝黑渐变、玻璃拟态边框与蓝紫微光，居中 Bento 卡片网格与玻璃文章面板；
  - `newspaper`（复古报纸）：旧纸米黄 + 深墨 + 红印章，报头与版次日期栏、主稿跨栏 + 三栏小报卡，文章页桌面双栏正文；
  - `minimal`（极简留白）：纯白 + 黑 + 灰细线，超大轮廓编号、细线分隔、大留白无阴影，窄版心克制排版。
- 主题只在管理端 `/admin/themes`（文章管理页顶部「主题」入口）切换，写入 `site_setting.theme`；所有访客看到同一站点主题，未设置或非法值回退 `classic`。
- 不再提供公开主题切换器、`/themes` 主题广场、`POST /theme` 或访客 `blog_theme` Cookie 偏好。
- 每套主题首页按自身设计采用不同文章预览布局（目录列表、双栏文档、三列瀑布流、杂志网格、时间线、文件表、Bento 网格、报纸多栏、极简编号列表等），统一保留每页 12 篇分页、`page`/`dir` 参数、目录筛选、标签展示与搜索入口。
- 所有公开页面（首页、文章详情/PDF、搜索/标签页、404 错误页）与后台管理页面都加载当前站点主题样式；后台保持统一操作布局，仅配色、字体与组件风格跟随主题。
- 交互与可访问性基线：390px 移动端无横向溢出、多列折叠为单列、可交互控件触控高度 ≥44px、正文阅读版心与字号行高舒适、代码块/宽表格横向滚动、图片与 PDF 响应式、`:focus-visible` 焦点清晰可见、动画遵循 `prefers-reduced-motion`，不依赖任何外部字体/图片/CDN。
- 静态设计原型与桌面/手机截图保留在 `prototype/`（预览入口 `prototype/themes/index.html`，40 张截图与汇总拼图在 `prototype/screenshots/`）供对照。

## 搜索与标签

- 公开页面顶部导航搜索框提交到 `/search?q=关键词`；多个空格分隔关键词需全部命中（AND），忽略大小写，字面匹配标题、摘要、正文与标签名；仅搜索已发布文章，结果发布日期倒序、每页 12 篇，复用当前主题文章卡片与分页。
- 后台文章管理列表支持 `/admin?q=关键词` 搜索，包含草稿。
- 一篇文章可拥有多个标签；文章编辑表单输入逗号分隔的标签（自动创建新标签），也可在文章列表与目录管理页批量加/移除标签。
- 标签名去首尾空格、忽略大小写唯一、最长 30 字；后台 `/admin/tags` 可重命名（关联同步更新）与删除（只解除关联，不删除文章）。
- 公开 `/tags` 只展示至少关联 1 篇已发布文章的标签及数量；`/tags/{标签}` 展示该标签下已发布文章的主题列表与分页，未知或无已发布文章返回 404。

## 目录管理

- 后台 `/admin/directories` 左侧目录树展示「未分类」与全部目录（含空目录），支持新建多级目录、重命名目录（子目录与文章路径同步更新）、删除空目录（非空目录拒绝删除）。
- 右侧文章列表支持按目录筛选、关键词搜索、分页与多选；可用原生 HTML5 拖拽把文章拖到左侧目录或「未分类」，也可使用批量移动按钮。
- 文章编辑表单提供「所在目录」输入框，可直接修改或输入新目录（自动创建）。
- 移动文章后原空目录保留，需在目录管理中手动删除；公开首页目录导航只显示包含已发布文章的目录。

## 快速开始

1. 创建数据库（首次）：

   ```sql
   CREATE DATABASE IF NOT EXISTS roamcattery_blog
     CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
   ```

2. 启动：

   ```bash
   ./mvnw spring-boot:run
   ```

   如果本机已安装 Maven，也可以 `mvn spring-boot:run`。

3. 访问：

   - 博客首页：<http://localhost:8080/>
   - 后台管理：<http://localhost:8080/admin>
   - 默认管理口令：`admin123`（生产环境请用环境变量修改）

## 文章上传

- 进入后台「上传文章」，可一次选择多个文件。
- `.md` / `.markdown` / `.txt` 作为 Markdown 文章导入：标题取首个 `# 标题`，没有则用文件名；摘要自动截取正文前 140 字；单个文件最大 2MB。
- `.pdf` 保存到 `data/uploads/`（可通过 `BLOG_UPLOAD_DIR` 修改），生成一篇 PDF 文章，首页和文章页带 PDF 标识并嵌入预览；单个 PDF 最大 50MB，单次请求最大 200MB。
- 不支持的文件类型会跳过并在页面提示，不影响同批其它文件。

## Gitee OAuth 授权与仓库同步

Gitee 同步支持两种登录方式（任选其一）：

### 方式一：Gitee OAuth 授权登录

1. 在 [Gitee 第三方应用](https://gitee.com/oauth/applications/new) 创建应用（权限勾选 `projects`），应用回调地址填写后台同步页显示的回调地址，默认是 `http://localhost:8080/admin/gitee/callback`（必须完全一致）。
   注意：Client ID / Client Secret 是第三方应用详情页里的应用凭据，不是 Gitee 用户名和账号密码。
2. 进入后台「Gitee 同步」，填写 Client ID、Client Secret、仓库（`owner/repo`，默认 `ddlwwc/roamcattery-blog`）、分支（默认 `master`）、Markdown 所在目录（默认 `posts`，留空为仓库根目录）。
3. 点击「保存并授权 Gitee」，在 Gitee 授权页登录并同意授权，回调后页面显示已授权账号。
4. 点击「开始同步」。

### 方式二：Gitee 私人令牌登录

1. 在 [Gitee 私人令牌](https://gitee.com/profile/personal_access_tokens) 页面生成个人访问令牌，权限勾选 `projects`。
2. 在后台「Gitee 同步」的「或使用 Gitee 私人令牌登录」卡片粘贴令牌，点击「保存并验证令牌」，页面提示已登录账号即可。
3. 点击「开始同步」。令牌保存在 `site_setting` 表中，重启服务仍然有效；点击「取消 Gitee 登录/授权」可清除。

同步规则：

- 同步范围是所选目录及其子目录下的 `.md` / `.markdown` / `.txt`，忽略 `.` 开头的隐藏目录/文件
- 按 Gitee 仓库中的目录结构保存文章（`post.dir_path`），首页左侧目录树展示并可点击目录筛选（包含子目录文章）
- 同一仓库路径的文章按 `仓库/路径` 识别：首次同步新增，再次同步只更新标题、摘要、正文，不覆盖手动设置的目录与标签；新同步文章使用仓库目录、标签为空；不重复创建，也不自动删除已有文章
- 同步不会覆盖新建/上传的非同步文章；PDF 不参与仓库同步
- 点击「开始同步」后立即返回并进入监控页（`/admin/sync/monitor`），后台用线程池并发拉取文件（默认 6 并发，可用 `GITEE_SYNC_THREADS` 调整，范围 1-16）；监控页每 0.8 秒刷新进度条、总数/已处理/新增/更新/失败计数和失败明细，并展示最近 10 个任务记录
- 同步任务同时持久化到 `sync_task` 表并按开始时间倒序保留最近 50 条（清理最旧的非运行中记录）；`/admin/sync/history` 展示完整的历史任务、触发方式、计数、消息与失败明细并链接到监控详情；服务重启后仍能查看已完成/失败任务，遗留的运行中任务启动时会被标记为失败（服务重启导致任务中断）
- 自动同步在同步页保存设置（`POST /admin/sync/auto`），调度器按 `BLOG_AUTO_SYNC_CHECK_MS`（默认 60000 毫秒）检查是否到期；仅在已配置合法仓库、存在可用访问令牌且没有运行中任务时触发，未授权或未配置时静默跳过；已有任务运行时跳过本次检查，待任务结束后下一次到期检查再触发；保存设置会重置计时基准，应用重启后以最近一条定时同步的开始时间为基准（无记录时以启动时刻为基准）
- 同一时间只允许一个同步任务运行；运行中再次点击会提示稍后再试
- OAuth 令牌保存在 `site_setting` 表，access_token 过期前会自动用 refresh_token 刷新；失效时在同步页重新点击授权即可
- 后台可点击「取消 Gitee 登录/授权」清除登录令牌

## 配置

| 环境变量 | 默认值 | 说明 |
| --- | --- | --- |
| `DB_USERNAME` | `root` | MySQL 用户 |
| `DB_PASSWORD` | `123456` | MySQL 密码 |
| `SERVER_PORT` | `8080` | 服务端口 |
| `BLOG_ADMIN_PASSWORD` | `admin123` | 后台口令，留空则禁用后台 |
| `BLOG_SEED_DEMO` | `true` | 空库首次启动时是否写入示例文章 |
| `BLOG_UPLOAD_DIR` | `data/uploads` | PDF 附件与 `images/` 图片保存目录 |
| `BLOG_SITE_URL` | `http://localhost:8080` | 站点规范地址，用于 RSS/Atom、sitemap、canonical、Open Graph 与分享链接（生产建议设为正式域名，如 `https://new.roamcattery.com`） |
| `BLOG_JWT_SECRET` | 空 | JWT 签名密钥；留空则首次启动时随机生成并保存到 `site_setting` 表的 `jwt.secret`，重启后继续使用 |
| `BLOG_JWT_EXPIRE_DAYS` | `365` | 后台登录 JWT 有效天数 |
| `GITEE_SYNC_THREADS` | `6` | Gitee 同步的并发线程数（1-16） |
| `GITEE_API_BASE` | `https://gitee.com/api/v5` | Gitee API 基础地址（测试时指向本地 stub） |
| `BLOG_AUTO_SYNC_CHECK_MS` | `60000` | 自动同步调度器检查是否到期的间隔（毫秒） |
| `THYMELEAF_CACHE` | `true` | 是否缓存 Thymeleaf 模板；本地开发改模板时可设为 `false` |

数据库连接串在 `src/main/resources/application.yml` 的 `spring.datasource.url` 中，默认库名 `roamcattery_blog`。

## 性能与安全

- **响应压缩**：Tomcat gzip 压缩（`server.compression`）覆盖 HTML/CSS/JS/JSON/XML/RSS/Atom，首页约 14KB→3.7KB、3MB RSS→约 0.9MB、1.3MB 长文页→约 0.44MB；RSS/Atom/sitemap 使用弱 ETag，支持 `If-None-Match` 条件请求直接返回 304。
- **缓存策略**：RSS/Atom/sitemap `Cache-Control: public, max-age=300`；静态 CSS/JS `max-age=3600, public`；图片 `/media/...` 一年 immutable；PDF `/files/{id}` 24 小时私有缓存；后台 `/admin/**` 响应 `Cache-Control: no-store` 与 `X-Robots-Tag: noindex, nofollow`。
- **查询与数据库**：首页/搜索/标签/后台/回收站列表查询不加载大字段 `content_md`（保留阅读时长所需的 `content_text`）；公开首页目录计数改为数据库 `GROUP BY`；相关文章只查询同目录/共享标签候选；批量发布/转草稿使用单条 SQL 更新而非重写整篇内容；升级库启动时由 `DatabaseIndexMigrator` 幂等补齐 `idx_post_public_list`、`idx_post_admin_list`、`idx_post_due`、`idx_post_dir` 索引（定时发布轮询与列表/目录筛选均走索引）。
- **安全加固**：统一安全响应头（`X-Content-Type-Options: nosniff`、`X-Frame-Options: SAMEORIGIN`、`Referrer-Policy`、`Permissions-Policy` 与基础 CSP）；后台口令连续失败 8 次/15 分钟临时限流，成功登录清零；`BLOG_SITE_URL` 为 `https://` 时登录 Cookie 自动加 `Secure`；文章标题 ≤255 字/摘要 ≤500 字/上传 Markdown ≤2MB/PDF ≤50MB 校验；图片扩展名与文件魔数双校验并拒绝 SVG；媒体路径严格正则匹配防止路径穿越。
- **可访问性与体验**：Markdown 图片输出 `loading="lazy"` 与 `decoding="async"`；文章标题锚点带滚动偏移；后台、相关文章、上下篇、标签与分页控件移动端触控高度 ≥44px；草稿预览页顶部显示管理员预览横幅并保持 `noindex,nofollow`；新增站点 favicon 并避免额外 404 请求。

## Docker 镜像与 CI/CD 部署

仓库同时支持 GitHub Actions 与 Gitee Go 两条流水线，均为手动触发，最终都通过 Docker Compose 部署到同一台 ECS。

### GitHub Actions

工作流配置在 `.github/workflows/deploy-ecs.yml`（GitHub 仓库 Actions 页面选择 **Deploy to Aliyun ECS** 后点击 **Run workflow** 触发）：

1. **构建镜像**：JDK 25 + Maven 执行 `mvn -B clean package -DskipTests`，再执行 `mvn -B jib:buildTar -DskipTests`，并把 `target/jib-image.tar` 压缩为 `jib-image.tar.gz`。
2. **主机部署**：通过 SSH 把镜像包上传到 ECS 的 `/opt/roamcattery-blog/.incoming/jib-image.tar.gz`，再执行 `.github/scripts/deploy-ecs.sh` 完成解压、`docker load`、重建容器、健康检查、镜像版本校验和 Nginx 刷新。

首次使用需在 GitHub 仓库 **Settings → Secrets and variables → Actions** 配置以下 Repository secrets：

| Secret | 说明 |
| --- | --- |
| `ECS_HOST` | ECS 公网 IP（当前为 `8.140.245.218`） |
| `ECS_PORT` | SSH 端口，可留空，默认 `22` |
| `ECS_USER` | SSH 用户（`root`） |
| `ECS_SSH_PRIVATE_KEY` | SSH 私钥（对应 ECS `~/.ssh/authorized_keys` 中的公钥） |

### Gitee Go

流水线配置在 `.workflow/docker-deploy.yml`（Gitee Go 页面手动点击「运行」触发）：

1. **构建镜像**：Gitee Go 的 Maven 3.9.12 + JDK 25 执行 `mvn -B clean package -DskipTests`，再执行 `mvn -B jib:buildTar -DskipTests`。Jib 插件配置在 `pom.xml` 中（基础镜像 `eclipse-temurin:25-jre`，JVM 参数 `-Xms64m -Xmx256m -XX:MaxMetaspaceSize=192m`），无需 Docker 守护进程或外部镜像仓库，直接产出 Docker 兼容的 `target/jib-image.tar`。
2. **主机部署**：Gitee Go 把镜像 tar 作为制品下载到目标主机 `~/gitee_go/deploy/output.tar.gz`，部署脚本解包后执行 `docker load`，再用 Docker Compose 启动应用容器。

主机侧约定（首次部署自动创建）：

- 部署目录 `/opt/roamcattery-blog`：`docker-compose.yml`、`.env`（权限 600，首次部署随机生成数据库密码、后台口令和 JWT 密钥，不写入仓库）、`data/uploads`（PDF 附件与 `images/` 图片持久化目录）；部署脚本会为 `BLOG_SITE_URL` 提供默认 `https://<PUBLIC_HOST>`，已存在的旧 `.env` 可在其中追加 `BLOG_SITE_URL=https://new.roamcattery.com`。
- 容器名 `roamcattery-blog`，端口 `8091 -> 8080`；镜像标签 `roamcattery-blog:latest` 并保留按构建时间命名的历史镜像标签。
- 复用主机已有的 `blog-mysql` 容器（通过其所在 Docker 网络访问），只创建独立数据库 `roamcattery_blog` 和账号 `roamcattery`，不会修改已有 `blog` 库和 `blog-app` 容器。
- 公网入口：部署脚本会写入 `/etc/nginx/conf.d/roamcattery-blog.conf`，把 `http://new.roamcattery.com/` 反向代理到 `127.0.0.1:8091` 并校验返回 200；`new.roamcattery.com` 走泛域名解析到同一台主机。可通过主机 `.env` 的 `PUBLIC_HOST` 改为其他域名。原有 `blog.roamcattery.com` 指向旧应用的配置保持不变。
- 应用通过 `SPRING_DATASOURCE_URL` 环境变量连接容器网络内的 MySQL；后台口令保存在 `/opt/roamcattery-blog/.env` 的 `BLOG_ADMIN_PASSWORD` 中。

## 目录结构

```
src/main/java/com/roamcattery/blog/
├── BlogApplication.java
├── config/        # MyBatis-Plus 分页、后台登录拦截、示例数据
├── post/          # 文章、标签、目录、上传、图片、定时发布、草稿预览、Gitee OAuth 同步
├── site/          # 站点规范地址、RSS/Atom、sitemap/robots、归档页与 SEO
├── theme/         # 10 套主题目录与站点主题管理
└── render/        # Markdown 渲染、自动目录与代码块标记
src/main/resources/
├── application.yml
├── schema.sql
├── static/css/style.css
├── static/js/blog.js
└── templates/     # Thymeleaf 页面（首页、详情、后台、上传、同步）
```

## 说明

- 后台使用 JWT 登录：登录后签发 JWT 存入 `blog_admin_token` Cookie（`HttpOnly` + `SameSite=Lax`，默认 365 天）；JWT 签名密钥持久化在数据库，所以重启服务不需要重新登录；点击后台「退出」会清除 Cookie，需要重新登录。OAuth 授权流程中的 state 仍临时使用 HttpSession（重启服务不影响已登录状态）。
- `schema.sql` 每次启动执行（`CREATE TABLE IF NOT EXISTS`，幂等）；启动迁移会为升级库幂等补充 `post.scheduled_at`、`post.deleted_at`、`post.word_count` 列与列表/定时发布/目录索引，并把现有 `post.dir_path` 回填到 `directory` 表、从 `content_text` 回填字数。
- Markdown 渲染结果统一经过 jsoup 白名单清洗：保留标题、段落、代码块、表格、引用、图片、链接、`details/summary` 等安全标签与常见属性，移除 `<script>`、`<iframe>`、事件处理器、`javascript:` 链接与内联 `style`；站内相对链接与 `#锚点` 保持原样，RSS/Atom 中再转为绝对地址。
- 站点规范地址由 `BLOG_SITE_URL` 控制（本地默认 `http://localhost:8080`，生产应设为 `https://new.roamcattery.com`），RSS/Atom、sitemap、canonical、Open Graph、JSON-LD 与订阅正文中的相对链接均基于它生成。
- 草稿不会出现在首页，也不能通过 `/posts/{id}` 或 `/files/{id}` 公开访问。
- 文章删除会移入回收站并记录 `deleted_at`；启动迁移会为升级库幂等补充 `post.deleted_at` 列。回收站文章对公开页面与 Gitee 同步均隐藏，恢复后按原状态重新生效；原定时文章若在回收站期间已过期，恢复时转为草稿。
- 测试使用独立 MySQL 测试库 `roamcattery_blog_test` 与本地 Gitee API stub，不会读写业务库 `roamcattery_blog`。
