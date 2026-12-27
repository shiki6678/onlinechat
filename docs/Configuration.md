# 后端配置与启动

## 本地开发

使用 JDK 25、Maven、MySQL 和 Redis。将 IDEA 运行配置的工作目录设为后端仓库根目录，即包含 `pom.xml` 的目录。默认使用 `dev`。

首次配置时在该目录执行以下 PowerShell 命令。已有 `.env` 时保留本机配置。

```powershell
if (-not (Test-Path -LiteralPath .env)) {
    Copy-Item -LiteralPath .env.example -Destination .env
}
```

填写数据库账号、密码、发件邮箱及 SMTP 授权码，按需调整连接地址。启动前确保开发库已建表、Redis 已启动。首次部署请先[创建空库并初始化](sql/README.md)。

```powershell
mvn spring-boot:run
```

- `application.yml` 保存公共配置。`application-dev.yml` 从工作目录读取 `.env`，按 Java properties 解析。不要添加 `export` 或包裹值的引号，反斜杠需转义。也可以直接设置同名进程环境变量，它们优先于文件内容。
- `SPRING_PROFILES_ACTIVE` 必须在启动前指定。不要把它放进只有 dev 才会读取的文件。
- 阿里云 OSS SDK 直接读取进程里的 `OSS_ACCESS_KEY_ID` 与 `OSS_ACCESS_KEY_SECRET`，可通过 IDEA 环境变量设置。Spring 导入的文件不会自动变成系统环境变量。
- Vue 开发服务器将 `/api` 转发到本机 8080 端口。生产反向代理也需去掉 `/api` 前缀。浏览器端不要存放数据库、邮箱或 OSS 密钥。

## 生产部署

运行前由部署环境注入下表中的配置。仅启用 `prod`，不要把开发机的 `.env` 打进镜像或复制到服务器。使用独立的生产数据库账号和 Redis 实例，网站通过 HTTPS 访问。

| 变量 | 说明 |
| --- | --- |
| `SPRING_PROFILES_ACTIVE` | 设置为 `prod` |
| `DB_URL`、`DB_USERNAME`、`DB_PASSWORD` | 必填，JDBC URL 不包含凭证 |
| `DB_POOL_SIZE` | Hikari 最大连接数，默认 10，最小空闲数为 2 |
| `REDIS_HOST`、`REDIS_PASSWORD` | 生产必填，开发默认 localhost 和空密码 |
| `REDIS_PORT`、`REDIS_DATABASE` | 默认 6379 和 0 |
| `MAIL_USERNAME`、`MAIL_PASSWORD` | 必填，发件人邮箱和 SMTP 授权码 |
| `MAIL_HOST`、`MAIL_PORT` | 默认 smtp.qq.com 和 465，使用 SSL |
| `OSS_ACCESS_KEY_ID`、`OSS_ACCESS_KEY_SECRET` | 头像上传需要的进程环境变量 |

生产配置启用 Secure Cookie，关闭 MyBatis SQL 输出和默认错误响应中的异常详情。开发与生产都关闭 SMTP 调试。变更配置后重启服务，确认 `/auth/csrf` 的响应 Cookie 包含 Secure、HttpOnly、SameSite=Lax。通过 HTTPS 检查登录、刷新与登出。

## 测试与凭证管理

只在隔离的开发或测试环境执行集成测试。非容器测试复用 Spring Boot 的配置加载流程，并拒绝启用 prod 的连接配置。并发测试需要创建和删除临时测试库的权限。

```powershell
mvn test "-Dtest=ProductionSettingsTests"
mvn package "-Dverify.mysql=true" "-Dverify.likes=true" "-Dverify.follow=true" "-Dverify.barFollow=true" "-Dverify.recommend=true" "-Dverify.moderationConcurrency=true" "-Dverify.sessions=true"
```

不要提交实际凭证。曾进入 Git 历史的密码或授权码应在对应服务端轮换，更新本机配置后验证新凭证，并确认旧凭证已失效。发布时使用新构建产物，避免复用旧 JAR。
