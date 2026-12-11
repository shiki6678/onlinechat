# 用户主页帖子分页接口

更新日期：2026-12-11。

## 请求

```http
GET /user/3/posts?page=1
```

浏览器经现有代理请求 `/api/user/3/posts?page=1`。该 GET 允许游客访问，不需要 CSRF；服务端根据会话中的 `LoginUser` 判断是否为目标作者本人。

| 参数 | 位置 | 约定 |
| --- | --- | --- |
| userId | 路径 | 目标作者 ID，正整数且不超过 Java Integer 范围 |
| page | 查询 | 默认 1，正整数且不超过 Java Integer 范围 |

每页固定 20 条，不接收可修改分页大小、作者或状态的业务参数。额外的 size、authorId、status、viewerId、isSelf、canEdit 查询参数不会改变查询范围或身份判定。

## 帖子状态约定

| post.status | 含义 | 本人访问 | 游客或其他用户访问 |
| --- | --- | --- | --- |
| 0 | 管理员屏蔽 | 不返回 | 不返回 |
| 1 | 正常/公开 | 返回 | 返回 |
| 2 | 隐藏，仅作者本人可见 | 返回 | 不返回 |
| 其他值 | 不在当前可见状态范围 | 不返回 | 不返回 |

本人访问只匹配 status IN (1, 2)，total 统计公开和隐藏帖子；游客或其他登录用户只匹配 status=1，total 不包括隐藏帖子。管理员屏蔽和其他状态在两种范围中均不计入列表或 total。这组值仅用于帖子，不改变 user.status 的含义。

原软删除已在阶段 2 改为隐藏（1 → 2），并配套调整详情权限和前端提示，状态 2 统一解释为隐藏。阶段 3 新增独立永久删除，直接移除帖子行，不使用预删除缓冲期，也不批量改写或清理数据库。操作接口见 [帖子可见性、隐藏与永久删除](API-PostVisibility.md)，实施顺序见 [实施计划](PLAN-PostVisibility-AndDeletion.md)。

## 查询与返回

Service 先校验目标用户存在且账号状态为 1，再用值相等判断会话 userId 是否等于路径 userId。本人查询筛选 `author_id=userId AND status IN (1, 2)`；非本人筛选 `author_id=userId AND status=1`。身份范围在数据库分页和统计前决定，不能先查全量再在页面过滤。两种身份均按 create_time 降序、post_id 降序稳定排序，只读取列表需要的帖子列，不查询正文。

本页所属吧 ID 去重后批量查询吧名，最多一次补充查询；不逐帖查询。吧记录缺失时保留帖子、barName 返回“未知吧”；异常历史记录没有 barId 时，该字段为 null。

```json
{
  "code": 1,
  "msg": "success",
  "data": {
    "records": [
      {
        "postId": 12,
        "title": "第一篇帖子",
        "createTime": "2026-12-09T10:00:00",
        "barId": 7,
        "barName": "摄影吧",
        "status": 1,
        "count": 3
      }
    ],
    "current": 1,
    "size": 20,
    "total": 1,
    "pages": 1
  },
  "errorCode": null
}
```

records 每项包含上述七个字段，status 供本人列表区分公开和隐藏；非本人响应中该字段始终为 1。新增 count 为正常评论数，直接读取 post.count，不逐帖统计评论；新增评论及删除评论通过事务维护增减。数据库字段为 INT UNSIGNED，Java 使用 Long 接收完整范围，正常无评论返回0。不返回正文、账号私有字段或未实现的浏览量/点赞数。时间沿用现有 LocalDateTime 序列化约定。分页响应可能包含 MyBatis-Plus 的其他框架字段，调用方忽略不用的字段即可。

count 同步增加到吧内帖子列表，计数口径、事务维护及历史数据校准见 [帖子评论计数](API-PostCommentCount.md)。

当前身份可见范围内没有帖子时返回成功，records 为 []、total 为 0。只有隐藏帖的作者会看到这些帖子，游客访问该作者则得到空列表。超过末页同样返回空 records，current 保留请求页码；不自动回到第一页。空页不补查吧名。

## 错误

| HTTP | errorCode | 情况 |
| --- | --- | --- |
| 400 | VALIDATION_FAILED | userId 非正数或 page 小于 1 |
| 400 | REQUEST_INVALID | 参数不是整数或超过 Integer 范围 |
| 404 | USER_NOT_FOUND | 目标用户不存在、屏蔽或预删除 |
| 500 | INTERNAL_ERROR 等 | 数据库或其他服务异常，不伪装为空列表 |

沿用 SecurityConfig 的禁止缓存响应头。仅精确放行 GET `/user/{userId}/posts`，其他方法不会因此获得游客访问权限；旧 `/user/profile` 的认证规则继续保留。

## 实现位置与验证

- `post/controller/UserPostController.java`：接收目标 ID、页码与可空会话身份，调用 Service。
- `post/service/UserPostService.java`：参数和目标用户校验、本人判定、可见范围分页、批量补充吧名、组装 VO。
- `post/pojo/vo/GetUserPostsVo.java`：列表公开字段白名单。
- `post/pojo/entity/Post.java`：记录状态 0/1/2 的含义与可见范围。
- `config/SecurityConfig.java`：精确开放公开 GET。

回归覆盖公开查询只匹配 1、本人查询只匹配 1/2、管理员屏蔽和其他状态始终排除、按身份统计总数、参数伪造不能改变身份，以及同一 URL 在不同访问者下的结果隔离；保留双字段排序、分页、批量查吧名、异常参数、字段白名单和方法访问控制测试。

本步执行结果：`UserPostServiceTests` 15 项、`UserPostControllerTests` 20 项通过；全部现有 6 个后端测试类共 61 项通过，失败/错误均为 0，差异检查通过。JDK 25 下通过命令行预加载现有 Mockito agent，未修改依赖；显式运行现有测试类，避免 target 中已删除测试类的遗留产物干扰结果。

测试不创建或删除真实数据；内存 Mapper 验证不能替代实际 MySQL 分页 SQL 和浏览器联调。阶段 4 已配套接入前端真实列表、状态标识、加载更多与统一主页地址，相关改动待 review；前端新增18组场景、全部13套测试及构建通过，服务恢复后的游客真实列表、详情跳转与刷新已验证。本人隐藏帖及多页追加的真实联调仍未执行，详细范围见前端 `docs/session-auth.md`。
