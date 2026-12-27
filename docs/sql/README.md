# 钧雨论坛数据库初始化

新建环境只需导入一次 [init.sql](init.sql)。已有论坛数据的库请跳过此脚本。目录内其他 SQL 是早期迁移或计数校准脚本，不能按文件名顺序批量执行。

## 从空库启动

在后端仓库根目录打开终端，将命令中的账号换成具有建库和建表权限的本机账号，按提示输入密码。

```powershell
mysql --default-character-set=utf8mb4 --commands=ON -u root -p
```

`--commands=ON` 用于启用本地 `SOURCE` 命令。旧版客户端如果提示不支持该选项，可去掉它，或在数据库工具中直接打开并执行 SQL 文件。

在 MySQL 客户端执行以下语句。若库名已存在或查到了已有表，请停下并选用新的空库，不要覆盖现有库。

```sql
CREATE DATABASE heavyrain CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE heavyrain;
SHOW TABLES;
```

确认当前库为空后，在同一个客户端中执行以下命令。

```sql
SOURCE docs/sql/init.sql
SHOW TABLES;
```

脚本在当前选中的库中建表，不包含 `USE`、删表、业务数据或预置管理员。重复执行时同名表会报错。自定义库名时同步修改后端 `DB_URL`。新环境请使用独立的 Redis 实例或独立的逻辑库，避免使用旧库的会话及关系缓存。

## 结构核对

| 模块 | 表 |
| --- | --- |
| 用户和关系 | `user`、`user_follow` |
| 吧和关系 | `bar`、`bar_follow`、`bar_blacklist` |
| 帖子与讨论 | `post`、`post_like`、`comment` |
| 消息和管理 | `notifications`、`moderation_log` |

v1.0.0 共 10 张 InnoDB 表、90 个字段、36 个索引（含主键与唯一索引）和 17 条 CHECK 约束。脚本按开发库实际定义生成，保留各表排序规则、头像默认地址和字段注释，去掉开发库的自增计数。原库没有外键、视图、触发器、存储过程、函数或定时事件。

已在 MySQL 26.10.0 上用空库验证。选择其他版本时请确认支持 `utf8mb4_0900_ai_ci`、表达式默认值、CHECK 约束和业务 SQL 所用的锁定读语法，再执行[完整回归](../../README.md#回归和打包)。

## 初始化管理员

默认注册的是普通用户。首次部署时先正常注册，再由数据库维护者确认目标用户 ID 和邮箱。下面的示例需替换为实际值，确认查询结果只对应目标账号后再执行更新。更新后退出并重新登录，头像菜单中应显示“管理后台”。

```sql
SET @admin_id = 0;
SET @admin_email = 'replace-me@example.invalid';
SELECT user_id, username, email, role FROM `user`
WHERE user_id = @admin_id AND email = @admin_email;

UPDATE `user` SET role = 1
WHERE user_id = @admin_id AND email = @admin_email AND status = 1 AND role = 0;
```
