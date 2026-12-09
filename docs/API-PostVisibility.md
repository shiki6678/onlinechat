# 帖子详情可见性、隐藏与永久删除

更新日期：2026-12-09。对应隐藏与永久删除计划的阶段 2～3，前后端配套 review 和启用。

## 状态与读取范围

| 帖子状态 | 游客/其他用户 GET 详情 | 作者本人 GET 详情 |
| --- | --- | --- |
| 0 管理员屏蔽 | 404 | 404 |
| 1 正常/公开 | 200 | 200 |
| 2 隐藏 | 404 | 200 |
| 其他值或 null | 404 | 404 |

本人判定来自 `@AuthenticationPrincipal LoginUser` 的 ID 与帖子 authorId 的值相等比较，不接受查询参数指定当前访问者。查询允许游客经过安全过滤链，含身份相关结果的响应沿用 `Cache-Control: no-store`。

`GET /post/{postId}` 保留正文、作者等已有字段，并返回整数 status、布尔值 canHide 与 canDelete。只有当前会话为作者、帖子正常、作者展示记录存在且状态为正常时，canHide=true；隐藏帖的 canHide=false。可读详情的作者身份及作者记录有效时 canDelete=true，因此公开和隐藏帖都可以展示永久删除按钮。canHide 与 canDelete 是两个独立权限，屏蔽和其他状态仍然不会返回详情。

## 隐藏操作

```http
PATCH /post/12
```

无请求体，需要 Session 和 CSRF。Controller 仅接收 postId、会话身份并调用 `PostService.hidePost`；Service 校验参数、帖子存在且正常、访问者等于作者，再执行条件更新：

```sql
UPDATE post
SET status = 2
WHERE post_id = ? AND author_id = ? AND status = 1;
```

MyBatis-Plus 使用 `update(null, wrapper)`，不回写整条实体；检查影响行数为 1，避免并发状态变化被覆盖或误报成功。保持原有错误约定：未登录 401（缺少 CSRF 也可能先返回 403），非作者 403 NO_PERMISSION，不存在/不可见/已隐藏返回 404 POST_NOT_FOUND，条件更新未成功返回 500 UPDATE_FAILED。

成功响应为 `{code: 1, msg: "success", data: null}`。帖子行与正文继续保留，作者可重新读取详情；吧内公开列表和他人主页不会显示该帖子，作者主页的 1/2 范围继续包含它。

## 永久删除操作

```http
DELETE /post/12
```

无请求体，需要 Session 和 CSRF。`PostService.deletePost` 校验帖子 ID、会话身份、帖子存在及作者归属，再执行：

```sql
DELETE FROM post WHERE post_id = ? AND author_id = ?;
```

使用 `PostMapper.delete(wrapper)`，当前实体和配置未启用逻辑删除，因此直接移除对应行，不写任何删除状态。删除按作者归属校验，不依赖前端权限字段或请求中的 authorId；不返回被删正文，也不扩大屏蔽帖的读取范围。仅删除指定帖子，不批量删除同作者的其他帖子，不批量清理历史数据。

成功必须影响 1 行。帖子不存在或已经被并发删除返回 404 POST_NOT_FOUND；非作者 403 NO_PERMISSION；未登录与 CSRF 失败沿用安全过滤链；非法参数 400；异常的影响行数返回 500 DELETE_POST_FAILED。操作失败不回退为隐藏、不伪造成功。

成功返回 `{code: 1, msg: "success", data: null}`，后续任意身份查询该详情均为 404，列表也不能再次查询到已移除行。不增加回收站、缓冲期或恢复公开接口。

## 前端配套

旧删除 API/组件/composable 更名为 hidePost、HidePostDialog、useHidePost。入口、确认、进行状态及提示均使用“隐藏”；成功后留在当前详情并重新读取状态，显示“已隐藏 · 仅你可见”。详情刷新失败只重试 GET，不重发 PATCH。

PATCH 返回 404 时重新读取：此前已隐藏的帖子仍对作者可见，真正缺失/屏蔽则走详情 404。退出、换号、目标变化及身份版本变化使旧请求失效，不恢复旧隐藏正文。

永久删除使用独立的 deletePost、useDeletePost 和 DeletePostDialog，明确提示“无法恢复”；公开帖可隐藏或永久删除，隐藏帖仍可永久删除。两种操作互斥，删除成功后返回所属吧并重新查询列表；返回失败只重试导航，不再次删除。DELETE 的 CSRF 失败也不自动重放写请求。

## 验证

`PostVisibilityTests` 从隐藏阶段的 20 项扩展到 32 项，通过真实 Controller、Service 和安全链配合内存 Mapper，补充物理移除、指定帖子/作者范围、权限、参数/CSRF、重复/并发删除与后续详情 404。全部现有 7 个后端测试类共 93 项通过；未更改依赖，沿用 JDK 25 的现有 Mockito agent 预加载方式。

前端隐藏套件 18 组、永久删除套件 20 组，全部 12 套测试及构建通过。测试使用隔离内存数据或模拟 HTTP，不修改真实数据库；真实 MySQL 和浏览器隐藏/永久删除联调尚未执行。
