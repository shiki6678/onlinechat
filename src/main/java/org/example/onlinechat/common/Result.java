package org.example.onlinechat.common;


import lombok.Data;
import org.example.onlinechat.common.exception.ErrorCode;

@Data
public class Result {
    private Integer code;
    private String msg;
    private Object data;
    private String errorCode;
public static Result success(){
    Result result = new Result();
    result.setCode(1);
    result.setMsg("success");
    result.setData(null);
    return result;
}

public static Result success(Object data){
    Result result = new Result();
    result.setCode(1);
    result.setMsg("success");
    result.setData(data);
    return result;
}
    public static Result error(ErrorCode errorCode) {
        return error(errorCode, errorCode.getMessage());
    }

    public static Result error(ErrorCode errorCode, String msg) {
        Result result = new Result();
        result.setCode(0);
        result.setErrorCode(errorCode.name());
        result.setMsg(msg);
        result.setData(null);
        return result;
    }


}
