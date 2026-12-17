package org.example.onlinechat.post.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.RedisCommonString;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.post.mapper.PostLikeMapper;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PostLikeService {
    private final StringRedisTemplate stringRedisTemplate;
    private final PostLikeMapper postLikeMapper;
    private static final DefaultRedisScript<List> POST_LIKE_SCRIPT;

    static {
        POST_LIKE_SCRIPT = new DefaultRedisScript<>();
        POST_LIKE_SCRIPT.setLocation(
                new ClassPathResource("postLike.lua")
        );
        POST_LIKE_SCRIPT.setResultType(List.class);
    }

    public void postLike(LoginUser loginUser, Integer postId,Integer status) {
        Integer userId=loginUser==null?null:loginUser.userId();


        if(userId==null||postId==null||status==null||!(status.equals(1)||status.equals(2))|| userId<=0||postId<=0){
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }


        String target = "{" + postId + "}";

        String userKey =
                RedisCommonString.USER_LIKE_KEY.getKey() + target;

        String postKey =
                RedisCommonString.POST_LIKE_KEY.getKey() + target;

        String versionKey =
                RedisCommonString.POST_LIKE_VERSION_KEY.getKey() + target;


        List<String> keys=new ArrayList<>(Arrays.asList(userKey,postKey,versionKey));
        List<?> result = stringRedisTemplate.execute(
                POST_LIKE_SCRIPT,
                keys,
                userId.toString(),
                status.toString()
        );

        long delta = ((Number) result.get(0)).longValue();
        long count = ((Number) result.get(1)).longValue();
        long version = ((Number) result.get(2)).longValue();

    }
}
