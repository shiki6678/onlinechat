# 版本记录

## v1.0.0

钧雨论坛首个 MVP 版本。配套前端为 [OnlineChatWeb v1.0.0](https://github.com/shiki6678/onlinechatweb/tree/v1.0.0)。

- 账号支持邮箱验证码注册、Session 登录、资料编辑和用户关注。
- 支持发现吧、关注吧、发布和管理帖子、二级回复、点赞、搜索与消息通知。
- 吧主可管理本吧内容及黑名单。平台管理员可在全站管理用户和内容、强制下线并查询操作日志。
- 提供[空库初始化脚本](docs/sql/init.sql)、[运行配置说明](docs/Configuration.md)和[回归命令](README.md#回归和打包)。

已有开发库无需重新初始化。部署时请为生产环境单独配置 MySQL、Redis、SMTP 和 OSS。默认头像地址仍指向项目原有 OSS 资源。
