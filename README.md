# 钧雨论坛 · Spring Boot 后端

钧雨论坛是一个按兴趣吧组织内容的论坛练习项目。本仓库提供 HTTP 接口和数据访问层，配套页面位于 [OnlineChatWeb](https://github.com/shiki6678/onlinechatweb)。首次发布见 [v1.0.0 版本说明](CHANGELOG.md)。

用户可以创建和关注吧、发布帖子、参与两级讨论、点赞和关注作者。首页提供热门与最新排序，搜索覆盖帖子、吧和用户。消息中心支持未读计数、已读标记和关联评论定位。

## 本地运行

准备 JDK 25、Maven、MySQL 和 Redis。本项目使用 Spring Boot 4、Spring Security、Spring Session Redis 和 MyBatis-Plus。

**首次部署**请按[数据库初始化说明](docs/sql/README.md)创建空库，再导入 [init.sql](docs/sql/init.sql)。已正常运行的开发库无需导入。全量脚本已包含历史迁移的结构变更。

1. 在后端仓库根目录按 [配置说明](docs/Configuration.md) 准备本地 `.env`。已有配置时不要覆盖。
2. 启动 MySQL 和 Redis。邮件验证码需要 SMTP 授权码，头像上传需要 OSS 环境凭证及匹配的存储桶配置。
3. 在包含 `pom.xml` 的目录执行 `mvn spring-boot:run`。默认使用 dev 配置，监听 8080 端口。
4. 用另一个终端验证游客会话，然后按前端仓库说明启动 Vue。

```powershell
Invoke-RestMethod http://localhost:8080/auth/me
```

游客应收到 `code=1`、`data=null`。经前端代理访问同一接口时，路径为 `/api/auth/me`。该检查只验证 HTTP 和身份入口，完整的存储与业务验证见下文。

## 接口约定

- 返回结构为 `{ code, msg, data, errorCode }`。成功时 `code=1`。业务错误同时使用 HTTP 状态和 `errorCode`。
- 浏览器通过 `SESSION` Cookie 保持身份。写请求先读取 `GET /auth/csrf`，按返回的 `headerName` 和 `token` 设置请求头。登录、注册自动登录和退出后刷新令牌。
- 常规列表的 `page` 从 1 开始，每页 20 条。首页和发现吧支持 `sort=hot` 或 `sort=latest`。首页热门按评论数、创建时间、帖子 ID 降序排列。
- 普通用户的 `role=0`，平台管理员为 1。吧主身份由吧的创建者决定。管理员可以管理全站，吧主只管理自己创建且正常的吧。管理权限由服务端校验。

| 模块 | 主要入口 | 说明 |
| --- | --- | --- |
| 账号 | `/register/email`、`/register`、`/login`、`/logout`、`/auth/me` | 邮箱验证码、账号密码和会话管理 |
| 用户 | `/user/{userId}`、`/user/{userId}/posts`、`/user/likes` | [主页帖子与可见范围](docs/API-UserPosts.md) |
| 吧 | `/bar/list`、`/bar/{barId}`、`/bar/{barId}/posts`、`/bar/{barId}/follow` | 发现、查看、关注与取消关注 |
| 帖子 | `/post/create`、`/post/{postId}`、`/post/{postId}/like` | [编辑、隐藏、恢复与删除](docs/API-PostVisibility.md) |
| 讨论 | `/post/{postId}/comment`、`/post/{postId}/comment/{rootId}/replies` | 每个一级楼层预览最多三条回复，[计数维护](docs/API-PostCommentCount.md) |
| 搜索 | `/search/post`、`/search/bar`、`/search/user` | 按 keyword 查询 |
| 消息 | `/notification`、`/notification/unread-count` | [分类、跳转与已读语义](docs/API-Notifications.md) |
| 治理 | `/admin/**`、`/manage/**` | [管理角色、黑名单、封禁与日志](docs/API-Moderation.md) |

## 代码结构

业务模块位于 [src/main/java/org/example/onlinechat](src/main/java/org/example/onlinechat)。Controller 绑定请求和会话身份，Service 负责业务规则、权限判断与事务，Mapper 负责数据查询和写入。Redis 键集中维护在 `common/RedisCommonString.java`，点赞和关注脚本位于 [resources](src/main/resources)。

## 回归和打包

在独立开发或测试环境执行。默认 `mvn test` 会跳过需要显式开关的集成用例。完整验证需要可用的 Redis 和带完整表结构的 MySQL 测试库。并发测试会创建并清理随机命名的数据库。

```powershell
mvn package "-Dverify.mysql=true" "-Dverify.likes=true" "-Dverify.follow=true" "-Dverify.barFollow=true" "-Dverify.recommend=true" "-Dverify.moderationConcurrency=true" "-Dverify.sessions=true"
```

测试报告位于 `target/surefire-reports/`，可执行 JAR 位于 `target/`。打包后使用 `java -jar target/onlineChat-1.0.0.jar` 启动当前版本。生产配置与凭证要求见 [配置说明](docs/Configuration.md)。
