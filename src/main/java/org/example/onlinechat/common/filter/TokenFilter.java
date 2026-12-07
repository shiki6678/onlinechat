package org.example.onlinechat.common.filter;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.common.Result;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.config.JwtUtils;
import org.springframework.stereotype.Component;

import tools.jackson.databind.ObjectMapper;
import java.io.IOException;
@Component
@RequiredArgsConstructor
public class TokenFilter implements Filter {


    private final ObjectMapper objectMapper;


    @Override
    public void doFilter(ServletRequest request,
                         ServletResponse response,
                         FilterChain chain)
            throws IOException, ServletException
    {

        HttpServletRequest req = (HttpServletRequest) request;
        HttpServletResponse resp = (HttpServletResponse) response;
        if(isPublicRequest(req)){
           chain.doFilter(req,resp);
           return;
        }
        String authorization = req.getHeader("Authorization");
        if(authorization==null||!authorization.startsWith("Bearer ")){
            writeUnauthorized(resp, ErrorCode.AUTH_REQUIRED);
            return;
        }

        String token = authorization.substring(7).trim();

        if (token.isEmpty()) {
            writeUnauthorized(resp, ErrorCode.AUTH_REQUIRED);
            return;
        }

        Claims claims;
        try{
            //解析令牌
            claims=JwtUtils.ParserJWT(token);

        }
        catch(JwtException | IllegalArgumentException e){

            writeUnauthorized(resp, ErrorCode.TOKEN_INVALID);
            return;
        }
        //获取userid
        Object userid=claims.get("userid");
        //判断userid是否是Number类型
        if(!(userid instanceof Number)){
            writeUnauthorized(resp, ErrorCode.TOKEN_INVALID);
            return;
        }
        //先把userid强转为Number，再转为Integer类型
        Integer userId=((Number)userid).intValue();
        /*
         * 6. 把当前用户 ID 放入本次请求。
         * 后面的 Controller 可以使用 @RequestAttribute 获取。
         */
        req.setAttribute("userid",userId);
        //令牌没有问题，放行
        chain.doFilter(req,resp);

}
    private boolean isPublicRequest(HttpServletRequest req)
    {
        String uri=req.getRequestURI();
        String method=req.getMethod();

        // 浏览器跨域预检请求放行
        if ("OPTIONS".equalsIgnoreCase(method)) {
            return true;
        }
        // 登录、注册等公开接口放行
        if ("/login".equals(uri)
                || "/register".equals(uri)
                || "/register/email".equals(uri)
                || "/error".equals(uri)) {
            return true;
        }
        // 游客可查看帖子详情、吧详情
        if ("GET".equalsIgnoreCase(method)) {
            return uri.matches("/post/[1-9][0-9]*")
                    || uri.matches("/bar/[1-9][0-9]*")
                    || uri.matches("/bar/[1-9][0-9]*/posts");
        }

        return false;

    }




    private void writeUnauthorized(HttpServletResponse resp, ErrorCode code)
        throws IOException{
        Result result=Result.error(code);
        resp.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        resp.setCharacterEncoding("UTF-8");
        resp.setContentType("application/json;charset=UTF-8");


        objectMapper.writeValue(resp.getOutputStream(), result);
    }


}
