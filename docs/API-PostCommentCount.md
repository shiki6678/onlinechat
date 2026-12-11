# 帖子评论计数：接口与分步实施

日期：2026-12-11。用户已手动为 post 表添加 count，本次按阶段完成后等待 review，再提交推送。

## 分步范围

1. 后端：映射 count，吧内/用户主页帖子列表返回计数；评论发表与删除同步维护，并验证事务、提供历史校准 SQL。本阶段已实现，等待 review；未执行业务表校准。
2. 前端：两个列表读取并显示真实评论数，补充字段与展示回归；返回列表时重新查询新计数。本阶段待后端 review 通过后开始。

## 字段与接口

已通过只读元数据查询确认：post.count 为 `INT UNSIGNED NOT NULL DEFAULT 0`；post 和 comment 均为 InnoDB。Java 使用 Long 避免超过有符号 Integer 范围时溢出。

count 表示该帖子关联的正常评论（comment.status=1）数量，不包括屏蔽等其他状态。隐藏/屏蔽帖子仍保留其正常评论的计数，帖子可见范围继续由现有规则控制；不因隐藏操作清零。未来若实现评论屏蔽、恢复或其他状态修改，也须在事务中同步维护这一口径。

| 接口 | 返回字段变化 |
| --- | --- |
| GET /bar/{barId}/posts?page=1 | 每条 GetBarPostsVo 新增 count，保持作者信息、公开帖过滤及分页排序 |
| GET /user/{userId}/posts?page=1 | 每条 GetUserPostsVo 新增 count；本人仅查看1/2，其他访问者只查看1 |

两个列表直接选择 post.count，不逐帖查询 COUNT，也不改变分页 total 的含义：total 仍为帖子数量。新建帖子显式初始化 count=0，列表映射对旧空值或隔离测试数据兜底为0。

## 事务与并发顺序

发表评论、删除评论、永久删帖均保留 `@Transactional`，移除额外的 `SELECT ... FOR UPDATE` 查询。删除操作保留普通查询用于校验与返回业务错误，最终是否写入仍以条件 SQL 的影响行数为准。写入顺序统一为“帖子→评论”。

- 发表：先执行 `UPDATE post SET count = COALESCE(count,0)+1 WHERE post_id=? AND status=1`，要求影响1行，再插入正常评论。仅公开帖允许；更新0行返回 POST_NOT_FOUND，不执行插入；插入失败回滚先前的计数增加。
- 删除：普通查询校验本人、所属帖子及正常评论状态，先执行原子减计数，条件同时限定 `count>0` 及帖子当前可见范围（公开，或作者本人访问隐藏帖），再按评论ID、帖子ID、作者及正常状态条件删除评论。删除0行返回 COMMENT_NOT_FOUND，回滚先前的扣减；计数更新未影响1行而评论实际删除成功时，返回 UPDATE_FAILED 并回滚删除，防止负数和部分成功。
- 永久删帖：普通查询校验作者后，先按帖子ID和作者条件删除帖子，再清理该帖全部评论；计数随帖子行移除，无需逐评论扣减。清理异常会回滚帖子删除。已只读确认当前数据库没有引用 post 的外键；未来增加外键时须配套级联删除或重新调整清理顺序。

增减均在 SQL 中原子执行，不将 Java 读取到的旧计数加减后写回整条帖子。UPDATE/DELETE 自身仍会取得 InnoDB 写锁并持有到事务结束；移除的是额外锁定查询，并非取消数据库写锁。并发发表与删帖都先写目标帖子，后写评论，等待后重新匹配条件；帖子删除成功后不能再为它插入新评论。数据库上限溢出或其他更新异常也不能留下“评论成功、计数失败”的部分写入。

## 历史计数校准与启用顺序

只读检查时共104篇帖子，其中1篇存量计数与正常评论数量不一致。新增字段默认0不能自动补回旧评论，启用计数维护前需校准，否则旧帖删除评论可能因计数不足而被拒绝。

已准备 [校准 SQL](sql/2026-12-11-reconcile-post-comment-count.sql)，先列出差异，再按正常评论数修正，并查询剩余差异。可重复执行，不修改字段结构；脚本已在临时表中验证，但没有对业务表运行。

review 通过后，暂停评论新增、删除和其他状态写入，执行校准并确认差异为0，再启用本阶段版本、恢复写入。不要在活跃评论写入期间运行全量校准，避免旧快照覆盖并发增量。

## 验证

后端8个测试类共123项通过，失败/错误均为0。吧内及主页列表回归包含 count 字段、完整无符号范围、空值兜底、原有可见范围、分页和批量查询；同时修复旧 PostVisibilityTests 缺少 PostService/CommentMapper 测试 Bean 的问题，保留原46项回归。

新增 `CommentCounterMySqlTests` 14项，使用真实 Spring 事务、MyBatis Mapper 和 MySQL。测试仅在同一连接内创建与业务表同名的临时表，并通过 SHOW CREATE TABLE 确认临时属性后才写入；只复制结构，关闭连接自动清理，不修改真实帖子、评论或计数。覆盖提交增减、插入失败后回滚已增加的计数、计数溢出、计数不足后回滚评论删除、重复删除、防负数、权限/隐藏/屏蔽范围、新帖初值、永久删帖清理以及校准脚本。还通过注入条件删除0行及清理异常，验证先前扣减和帖子删除均被真实数据库事务回滚，并验证原子扣减对当前帖子状态的限制；未进行多线程并发压测。

该集成测试通过 `-Dverify.mysql=true` 显式启用；不启用时自动跳过，未新增测试数据库依赖。沿用项目现有 JDK25 Mockito agent，验证命令：

```powershell
$counterCp = (Get-Content -Raw target/verification/classpath.txt).Trim()
$counterAgent = ($counterCp -split ';') | Where-Object { $_ -match '[\\/]mockito-core[\\/].*\.jar$' } | Select-Object -First 1
mvn -q "-DargLine=-javaagent:$counterAgent" "-Dverify.mysql=true" "-Dtest=AuthMeTests,OnlineChatApplicationTests,BarPostServiceTests,UserDetailTests,UserPostServiceTests,UserPostControllerTests,PostVisibilityTests,CommentCounterMySqlTests" test
```

本阶段没有修改前端，没有执行真实评论发布、删除或历史校准。前端展示和完整浏览器联调留到下一阶段。
