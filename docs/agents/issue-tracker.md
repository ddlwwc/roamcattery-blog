# Issue tracker：Gitee Issues

这个 repo 的 issues 和 specs 存放在 Gitee Issues（`ddlwwc/roamcattery-blog`）中。所有操作使用本机已登录的 `gitee` CLI（Gitee CLI v0.3.4，已认证为 `ddlwwc`）。在 repo 内运行时 `-R` 可省略（从 git remote 推断）；在 repo 外运行时显式加上 `-R ddlwwc/roamcattery-blog`。

## 约定

- **Create an issue**: `gitee issue create -t "..." -b "..." --labels "..."`。多行 body 用 heredoc 或临时文件拼进 `-b`；需要 JSON 输出加 `-j`。issue 正文用中文。
- **Read an issue**: `gitee issue view <number> --json=number,title,body,state,labels,assignee,html_url`。
- **Read comments**: `gitee api /repos/ddlwwc/roamcattery-blog/issues/<number>/comments`（`gitee issue view` 的 `--json` 不含 comments）。
- **List issues**: `gitee issue list -s open --json=number,title,state,labels,assignee,body`，可按需用 `--labels`、`-A <login>` 过滤。
- **Comment on an issue**: `gitee issue comment <number> -b "..."`。
- **Apply / remove labels**: `gitee issue edit <number> --labels "a,b"` 写入完整 label 集合（替换语义）：先用 `view` 读当前 labels，合并或剔除后再写回。
- **Assign**: `gitee issue assign <number> <gitee-login>`（登录名，不是显示名）；wayfinder map 的 claim 即把 issue assign 给 `ddlwwc`。
- **Close / reopen**: `gitee issue close <number>` / `gitee issue reopen <number>`；关闭前先用 comment 说明原因。
- **Blocking**: Gitee 没有原生 issue dependencies。用 child issue body 顶部一行 `Blocked by: #<n>, #<n>` 表达；所有被列出的 issue 都关闭后，该 ticket 即 unblocked。
- **Sub-issue / parent**: Gitee 没有原生 sub-issues。用 child body 顶部一行 `Part of #<parent>` 表达归属。

只把 issues 提交到用户自己的 repo（`ddlwwc/roamcattery-blog`）；绝不向 `mattpocock/skills`（这些 skills 的来源 repo）提交 issue，除非用户拥有它。本 repo 的 `origin` 指向 Gitee，`gitee` CLI 默认使用对应 repo；首次 `gitee issue create` 前可用 `gitee repo view -R ddlwwc/roamcattery-blog`（或 `gitee api /repos/ddlwwc/roamcattery-blog`）确认目标。

## Pull requests 作为 triage surface

**PRs as a request surface: no.** _（如果这个 repo 把 external PRs 当作 feature requests，则设为 `yes`；`/zh-triage` 会读取这个 flag。）_

设为 `yes` 时，PRs 走与 issues 相同的 labels 和 states，使用 `gitee pr` 对应命令（`gitee pr view/list`、`gitee api /repos/<owner>/<repo>/pulls/<n>`）。Gitee 的 issue number 与 PR number 不是同一空间，引用 PR 时写明 `PR #<n>`。

## 当 skill 说 "publish to the issue tracker" 时

用 `gitee issue create` 创建一个 Gitee issue，并从 `docs/agents/triage-labels.md` 选择 label。

## 当 skill 说 "fetch the relevant ticket" 时

用 `gitee issue view <number>` 读取 issue 与 labels，用上面的 comments API 读取评论。

## Wayfinding 操作

供 `/zh-wayfinder` 使用。**map** 是单个 issue，以 **child** issues 作为 tickets。

- **Map**: 单个带 `wayfinder:map` label 的 issue，保存 Notes / Decisions-so-far / Fog body（label 不存在时先创建）。
- **Child ticket**: 新建 issue，body 顶部写 `Part of #<map>`，label 为 `wayfinder:<type>`（`research`/`prototype`/`grilling`/`task`）。一旦被 claim，用 `gitee issue assign <n> ddlwwc` 指派给 driving dev。
- **Frontier query**: 列出带 `Part of #<map>` 的 open issues，丢弃 body 中 `Blocked by:` 仍有 open issue 的，或已被 assign 的；按 map 顺序第一个胜出。
- **Claim**: `gitee issue assign <n> ddlwwc`，session 的第一次写入。
- **Resolve**: `gitee issue comment <n> -b "<answer>"`，然后 `gitee issue close <n>`，再向 map 的 Decisions-so-far 追加 context pointer（gist + link）。
