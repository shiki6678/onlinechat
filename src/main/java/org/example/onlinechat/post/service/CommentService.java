package org.example.onlinechat.post.service;

import lombok.RequiredArgsConstructor;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.post.mapper.CommentMapper;

import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.post.pojo.dto.CreateCommentDto;
import org.example.onlinechat.post.pojo.entity.Comment;
import org.example.onlinechat.post.pojo.entity.Post;
import org.example.onlinechat.post.pojo.vo.CreateCommentVo;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;


@RequiredArgsConstructor
@Service
public class CommentService {
    private final CommentMapper commentMapper;
    private final PostMapper postMapper;
    public CreateCommentVo createComment(LoginUser loginUser,
                                         Integer postId,
                                         CreateCommentDto createCommentDto) {
        Integer userId=loginUser==null?null: loginUser.userId();
        if(userId==null||userId<=0||postId==null||postId<=0){
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
        Post post=postMapper.selectById(postId);
        if(post==null||!Integer.valueOf(1).equals(post.getStatus())){
            throw new BusinessException(ErrorCode.POST_NOT_FOUND);
        }
        Comment comment=new Comment();
        comment.setContent(createCommentDto.getContent());
        comment.setAuthorId(userId);
        comment.setPostId(postId);
        comment.setCreateTime(LocalDateTime.now());
        int rows= commentMapper.insert(comment);
        if(rows!=1){
            throw new BusinessException(ErrorCode.CREATE_FAILED);
        }
        CreateCommentVo createCommentVo=new CreateCommentVo();
        BeanUtils.copyProperties(comment,createCommentVo);

        return createCommentVo;
    }

//    public Object getPostComments(Integer page, Integer postId) {
//    }
}
