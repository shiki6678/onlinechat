package org.example.onlinechat.common.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum ErrorCode {
    REQUEST_INVALID("请求格式或参数不正确"),
    VALIDATION_FAILED("参数校验失败"),
    NO_PERMISSION("无权操作"),
    BAR_ACCESS_DENIED("你已被限制访问该吧"),
    INVALID_CREDENTIALS("邮箱或密码错误"),
    CSRF_INVALID("页面凭证已失效，请刷新后重试"),
    AUTH_REQUIRED("请先登录"),
    TOKEN_INVALID("登录状态已失效，请重新登录"),

    USER_NOT_FOUND("用户不存在"),
    USER_STATE_CONFLICT("账号状态不允许该操作，请刷新后重试"),
    SESSION_CLEANUP_REQUIRED("仍有未清理的登录会话，请重新执行封禁后再解封"),
    BAR_NOT_FOUND("同好吧不存在"),
    POST_NOT_FOUND("帖子不存在或不可见"),
    COMMENT_NOT_FOUND("评论不存在"),
    NOTIFICATION_NOT_FOUND("通知不存在"),
    POST_STATE_CONFLICT("帖子状态已变化，请刷新后重试"),

    EMAIL_ALREADY_EXISTS("邮箱已被注册"),
    USERNAME_ALREADY_EXISTS("用户名已被占用"),
    BAR_NAME_ALREADY_EXISTS("吧名已被占用"),
    DATA_CONFLICT("数据已存在，请检查后重试"),

    VERIFICATION_CODE_EXPIRED("验证码已过期或未发送，请重新获取"),
    VERIFICATION_CODE_INVALID("验证码错误"),

    AVATAR_EMPTY("头像不能为空"),
    AVATAR_TYPE_UNSUPPORTED("头像格式不支持"),
    UPLOAD_TOO_LARGE("上传内容超过大小限制"),

    MAIL_SEND_FAILED("邮件发送失败，请稍后重试"),
    CREATE_FAILED("创建失败，请稍后重试"),
    FILE_UPLOAD_FAILED("头像上传失败，请稍后重试"),
    CREATE_POST_FAILED("创建失败，请稍后重试"),
    DELETE_POST_FAILED("删除帖子失败，请稍后重试"),
    CREATE_BAR_FAILED("创建失败，请稍后重试"),
    UPDATE_FAILED("更新失败，请稍后重试"),
    INTERNAL_ERROR("服务暂时出现问题，请稍后重试"),
    DELETE_FILED("删除失败请稍后再试");


    private final String message;
}
