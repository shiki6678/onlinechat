package org.example.onlinechat.post.service;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import lombok.RequiredArgsConstructor;

import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.bar.pojo.entity.Bar;
import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.post.pojo.dto.CreatePostDto;
import org.example.onlinechat.post.pojo.entity.Post;
import org.example.onlinechat.post.pojo.vo.CreatePostVo;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PostService {
    private final PostMapper postMapper;
    private final BarMapper barMapper;
    public CreatePostVo createPost(CreatePostDto createPostDto,Integer userid) {
        Post post=new Post();
        post.setAuthorId(userid);
        post.setBarId(createPostDto.getBarId());
        post.setContent(createPostDto.getContent());
        post.setTitle(createPostDto.getTitle());
        Bar bar = barMapper.selectById(createPostDto.getBarId());
        if (bar == null) {
            throw new IllegalArgumentException("同好吧不存在");
        }
        int rows=postMapper.insert(post);
        if(rows!=1){
            throw new IllegalStateException("创建帖子失败");
        }
        CreatePostVo createPostVo=new CreatePostVo();

        createPostVo.setBarId(post.getBarId());
        createPostVo.setAuthorId(post.getAuthorId());
        createPostVo.setPostId(post.getPostId());
        createPostVo.setTitle(post.getTitle());
        createPostVo.setContent(post.getContent());
        createPostVo.setCreateTime(post.getCreateTime());
        return createPostVo;
    }
}
