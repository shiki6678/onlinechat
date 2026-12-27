package org.example.onlinechat.common.exception;

import org.example.onlinechat.common.Result;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

import java.util.regex.Matcher;
import java.util.regex.Pattern;


@RestControllerAdvice
public class GlobalExceptionHandle {
    //数据库不匹配
    private static final Pattern DUPLICATE_KEY_PATTERN =
            Pattern.compile("for key '([^']+)'\\s*$");

    /*
    对可预测业务错误进行封装处理
     */
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<Result> handleBusinessException(
            BusinessException e) {

        ErrorCode code = e.getErrorCode();

        return ResponseEntity
                .status(statusOf(code))
                .body(Result.error(code, e.getMessage()));
    }

    /*
    数据库唯一字段处理
     */
    @ExceptionHandler(DuplicateKeyException.class)
    public ResponseEntity<Result> handleDuplicateKey(
            DuplicateKeyException e) {

        ErrorCode code = resolveDuplicateKey(e);

        return ResponseEntity
                .status(statusOf(code))
                .body(Result.error(code));
    }


    /*
    阿里云oss异常处理
     */
    @ExceptionHandler(ExternalServiceException.class)
    public ResponseEntity<Result> handleExternalServiceException(
            ExternalServiceException e) {

        ErrorCode code = e.getErrorCode();

        return ResponseEntity
                .status(statusOf(code))
                .body(Result.error(code));
    }

    /*
    为Valid校验设置异常处理器
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Result> handleValidationException(
            MethodArgumentNotValidException e) {
        ErrorCode code = ErrorCode.VALIDATION_FAILED;
        String message = e.getBindingResult() // 获取校验结果
                .getAllErrors()          // 获取所有校验错误
                .stream()                // 转为流，逐个处理
                .map(DefaultMessageSourceResolvable::getDefaultMessage) // 提取提示文字
                .filter(msg -> msg != null && !msg.isBlank())
                .findFirst()             // 取第一条有效提示
                .orElse(code.getMessage()); // 没有有效提示时使用默认文案
        return ResponseEntity
                .status(statusOf(code))
                .body(Result.error(code, message));
    }


    //负责处理必需请求体为空、JSON 不合法、JSON 字段类型无法转换等情况
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Result> handleUnreadableBody(
            HttpMessageNotReadableException e) {

        ErrorCode code = ErrorCode.REQUEST_INVALID;

        return ResponseEntity
                .status(statusOf(code))
                .body(Result.error(
                        code, "请求体缺失、格式错误或字段类型不正确"));
    }


    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<Result> handleMissingRequestParameter(
            MissingServletRequestParameterException e) {
        ErrorCode code = ErrorCode.VALIDATION_FAILED;
        return ResponseEntity.status(statusOf(code))
                .body(Result.error(code, "缺少必填参数 " + e.getParameterName()));
    }

    //请求参数类型异常处理
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Result> handleArgumentTypeMismatch(
            MethodArgumentTypeMismatchException e) {

        ErrorCode code = ErrorCode.REQUEST_INVALID;
        String message = "参数 " + e.getName() + " 格式不正确";

        return ResponseEntity
                .status(statusOf(code))
                .body(Result.error(code, message));
    }


    /*
 兜底异常处理
  */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Result> handleUnexpectedException(
            Exception e) throws Exception {

        // 已有 HTTP 状态的框架异常，交回 Spring 处理
        if (e instanceof ErrorResponse) {
            throw e;
        }

        ErrorCode code = ErrorCode.INTERNAL_ERROR;

        return ResponseEntity
                .status(statusOf(code))
                .body(Result.error(code));
    }

    /*
    处理缺少必需的请求部分
    如:修改资料接口要求 multipart 请求中包含 profile 部分。缺少它时，返回 HTTP 400
     */
    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<Result> handleMissingRequestPart(
            MissingServletRequestPartException e) {

        ErrorCode code = ErrorCode.REQUEST_INVALID;
        String message = "缺少请求部分：" + e.getRequestPartName();

        return ResponseEntity
                .status(statusOf(code))
                .body(Result.error(code, message));
    }

    //处理上传大小超限
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Result> handleUploadTooLarge(
            MaxUploadSizeExceededException e) {

        ErrorCode code = ErrorCode.UPLOAD_TOO_LARGE;

        return ResponseEntity
                .status(statusOf(code))
                .body(Result.error(code));
    }


    /*
    设置状态码映射:
    	请求内容不符合要求->400
    	身份认证失败->401
    	请求的业务资源不存在或不可见->404
    	请求与已有数据发生冲突->409
    	上传内容超过允许的大小->413
    	服务器端异常-500
    */
    private int statusOf(ErrorCode code) {
        return switch (code) {
            case VALIDATION_FAILED,
                 REQUEST_INVALID,
                 VERIFICATION_CODE_EXPIRED,
                 VERIFICATION_CODE_INVALID,
                 AVATAR_EMPTY,
                 AVATAR_TYPE_UNSUPPORTED -> 400;

            case NO_PERMISSION,
                 BAR_ACCESS_DENIED,
                 CSRF_INVALID -> 403;


            case INVALID_CREDENTIALS,
                 AUTH_REQUIRED,
                 TOKEN_INVALID -> 401;

            case USER_NOT_FOUND,
                 BAR_NOT_FOUND,
                 COMMENT_NOT_FOUND,
                 NOTIFICATION_NOT_FOUND,
                 POST_NOT_FOUND -> 404;

            case EMAIL_ALREADY_EXISTS,
                 POST_STATE_CONFLICT,
                 USER_STATE_CONFLICT,
                 SESSION_CLEANUP_REQUIRED,
                 USERNAME_ALREADY_EXISTS,
                 BAR_NAME_ALREADY_EXISTS,
                 DATA_CONFLICT -> 409;

            case UPLOAD_TOO_LARGE -> 413;


            case MAIL_SEND_FAILED,
                 FILE_UPLOAD_FAILED,
                 CREATE_BAR_FAILED,
                 CREATE_FAILED,
                 CREATE_POST_FAILED,
                 DELETE_POST_FAILED,
                 UPDATE_FAILED,
                 INTERNAL_ERROR ,
                 DELETE_FILED-> 500;
        };
    }

    /*
    数据库字段转换
     */
    private ErrorCode resolveDuplicateKey(DuplicateKeyException e) {
        String message = e.getMostSpecificCause().getMessage();

        if (message == null) {
            return ErrorCode.DATA_CONFLICT;
        }

        Matcher matcher = DUPLICATE_KEY_PATTERN.matcher(message);
        if (!matcher.find()) {
            return ErrorCode.DATA_CONFLICT;
        }

        // 例如：user.uk_user_email
        String keyName = matcher.group(1);

        // 去掉可能存在的表名前缀，得到 uk_user_email
        int separator = keyName.lastIndexOf('.');
        if (separator >= 0) {
            keyName = keyName.substring(separator + 1);
        }

        return switch (keyName) {
            case "uk_email" -> ErrorCode.EMAIL_ALREADY_EXISTS;
            case "uk_username" -> ErrorCode.USERNAME_ALREADY_EXISTS;
            case "bar_name" -> ErrorCode.BAR_NAME_ALREADY_EXISTS;
            default -> ErrorCode.DATA_CONFLICT;
        };
    }


}

