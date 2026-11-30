package org.example.onlinechat.post.service;


import lombok.RequiredArgsConstructor;

import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.bar.pojo.entity.Bar;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.post.pojo.dto.CreatePostDto;
import org.example.onlinechat.post.pojo.entity.Post;
import org.example.onlinechat.post.pojo.vo.CreatePostVo;
import org.example.onlinechat.post.pojo.vo.GetPostDetailVo;
import org.springframework.beans.BeanUtils;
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
            throw new BusinessException(ErrorCode.BAR_NOT_FOUND);
        }
        int rows=postMapper.insert(post);
        if(rows!=1){
            throw new IllegalStateException("创建帖子失败");
        }
        CreatePostVo createPostVo=new CreatePostVo();

        createPostVo.setBarId(post.getBarId());
        createPostVo.setPostId(post.getPostId());
        return createPostVo;
    }

    public GetPostDetailVo getPostDetail(Integer postId) {
        Post post=postMapper.selectById(postId);
        if (post == null || !Integer.valueOf(1).equals(post.getStatus())) {
            throw new BusinessException(ErrorCode.POST_NOT_FOUND);
        }

        GetPostDetailVo getPostDetail=new GetPostDetailVo();
        BeanUtils.copyProperties(post,getPostDetail);
        return getPostDetail;
    }
}
