# 消息通知接口

四个接口均从 Session 获取接收者。PUT 需要 CSRF Token，无需请求体。成功时返回统一的 `Result`，`code=1`。

| 方法 | 路径 | 成功时的 data |
| --- | --- | --- |
| GET | `/notification?page=1&category=all` | 分页对象 |
| GET | `/notification/unread-count` | 当前用户全部分类的未读数，整数 |
| PUT | `/notification/{notificationId}/read` | null |
| PUT | `/notification/read-all` | null |

## 分页与分类

`page` 从 1 开始，默认 1。每页 20 条，先按创建时间倒序，同一时间按通知 ID 倒序。分页字段为 `records`、`current`、`size`、`total`、`pages`。

| category | 范围 | type |
| --- | --- | --- |
| all（默认） | 全部 | 1 至 4 |
| comment | 评论帖子、回复评论 | 1、2 |
| like | 点赞帖子 | 3 |
| follow | 关注用户 | 4 |

## 列表字段与跳转

- 每条记录包含 `notificationId`、`type`、`read`（布尔值）、`createTime`、`readTime` 和 `targetAvailable`（布尔值）。
- `sender` 仅含 `userId`、`username`、`avatar`。发送者不存在或账号异常时为空，此时不显示用户链接。
- 先判断 `targetAvailable`。为 false 时保留通知及已读操作，显示目标已失效，不提供跳转。不可见目标的帖子和评论字段为空。
- 点赞使用 `postId` 和 `postTitle`。评论与回复还包含新评论的 `commentId`、`commentContent`。二级回复另有 `rootId`，用来展开所属一级评论。关注通知跳转至 `sender.userId` 对应的主页。
- 隐藏帖仅作者可见。一级评论已删除但仍保留回复时，有效回复仍可定位。已删除一级评论本身的通知不可跳转。

## 已读语义和错误

查询列表不会自动标记已读。全部已读覆盖所有分类和分页。重复标记保留首次阅读时间。失效通知仍计入未读数，直到被标记为已读。

非法页码、分类或 ID 返回 400。未登录返回 401，写请求缺少有效 CSRF 凭证返回 403。标记他人或不存在的通知统一返回 404 和 `NOTIFICATION_NOT_FOUND`。
