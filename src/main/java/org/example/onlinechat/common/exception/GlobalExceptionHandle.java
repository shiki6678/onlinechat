package org.example.onlinechat.common.exception;

import org.example.onlinechat.common.Result;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.io.IOException;


@RestControllerAdvice
public class GlobalExceptionHandle {

    @ExceptionHandler(value = Exception.class)
    public Result handleException(Exception e) {
        return Result.error("error");
    }


    @ExceptionHandler(MethodArgumentNotValidException.class)
    public Result handleValidException(MethodArgumentNotValidException e) {
        String msg = e.getBindingResult()
                .getFieldErrors()
                .stream()
                .map(FieldError::getDefaultMessage)
                .findFirst()
                .orElse("参数校验失败");
        return Result.error(msg);
    }

    @ExceptionHandler(DuplicateKeyException.class)
    public Result handleDuplicateKey(DuplicateKeyException e) {
        String msg = e.getMessage();
        if (msg != null && msg.contains("user.email")) {
            return Result.error("邮箱已被注册");
        }
        if (msg != null && msg.contains("user.username")) {
            return Result.error("用户名已被占用");
        }
        if(msg!=null&&msg.contains("bar.bar_name")){
            return Result.error("吧名已被占用");
        }
        // 其他唯一索引冲突
        return Result.error("数据已存在，请检查后重试");
    }

    @ExceptionHandler(BadCredentialsException.class)
    public Result handleBadCredentials(BadCredentialsException e) {
        return Result.error("邮箱或密码错误");
    }
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Result> handleBadInput(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Result.error(e.getMessage()));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Result> handleTooLarge(MaxUploadSizeExceededException e) {
        return ResponseEntity.status(413).body(Result.error("头像不能超过 2 MB"));
    }

    @ExceptionHandler({IOException.class, IllegalStateException.class})
    public ResponseEntity<Result> handleUpdateFailure(Exception e) {

        return ResponseEntity.internalServerError()
                .body(Result.error("操作，请稍后再试"));
    }
}
