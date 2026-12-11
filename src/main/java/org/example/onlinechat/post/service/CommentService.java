package org.example.onlinechat.post.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.config.DefaultAvatarUtils;
import org.example.onlinechat.post.mapper.CommentMapper;

import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.post.pojo.dto.CreateCommentDto;
import org.example.onlinechat.post.pojo.entity.Comment;
import org.example.onlinechat.post.pojo.entity.Post;
import org.example.onlinechat.post.pojo.vo.CreateCommentVo;
import org.example.onlinechat.post.pojo.vo.GetPostCommentsVo;
import org.example.onlinechat.post.pojo.vo.PostAuthorVo;
import org.example.onlinechat.user.mapper.UserMapper;
import org.example.onlinechat.user.pojo.entity.User;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;


@RequiredArgsConstructor
@Service
public class CommentService {
    private final CommentMapper commentMapper;
    private final PostMapper postMapper;
    private final UserMapper userMapper;

    @Transactional
    public CreateCommentVo createComment(LoginUser loginUser,
                                         Integer postId,
                                         CreateCommentDto createCommentDto) {
        Integer userId=loginUser==null?null: loginUser.userId();
        if(userId==null||userId<=0||postId==null||postId<=0){
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
        // 原子更新同时检查当前帖子状态；无需先执行额外的锁定查询。
        if (postMapper.incrementCommentCount(postId) != 1) {
            throw new BusinessException(ErrorCode.POST_NOT_FOUND);
        }
        Comment comment=new Comment();
        comment.setContent(createCommentDto.getContent());
        comment.setAuthorId(userId);
        comment.setPostId(postId);
        comment.setStatus(1);
        comment.setCreateTime(LocalDateTime.now());
        int rows= commentMapper.insert(comment);
        if(rows!=1){
            throw new BusinessException(ErrorCode.CREATE_FAILED);
        }
        CreateCommentVo createCommentVo=new CreateCommentVo();
        BeanUtils.copyProperties(comment,createCommentVo);

        return createCommentVo;
    }
    //分条数查询评论，每次20条
    public IPage<GetPostCommentsVo> getPostComments(Integer page, Integer postId, LoginUser loginUser) {
        if (postId == null || postId <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "帖子 ID 不正确");
        }
        if (page == null || page < 1) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "页数信息错误");
        }
        Post post = postMapper.selectById(postId);
        if (post == null) {
            throw new BusinessException(ErrorCode.POST_NOT_FOUND);
        }
        Integer userId = loginUser == null ? null : loginUser.userId();
        boolean isAuthor = userId != null && userId.equals(post.getAuthorId());
        boolean canRead = Integer.valueOf(1).equals(post.getStatus())
                || (Integer.valueOf(2).equals(post.getStatus()) && isAuthor);
        if (!canRead) {
            throw new BusinessException(ErrorCode.POST_NOT_FOUND);
        }
        /*
        * 指定获取帖子的查询语句
        * */
        LambdaQueryWrapper<Comment> wrapper = new LambdaQueryWrapper<>();
        wrapper.select(
                Comment::getCommentId,
                Comment::getPostId,
                Comment::getAuthorId,
                Comment::getContent,
                Comment::getCreateTime
                ).eq(Comment::getPostId, postId)
                .eq(Comment::getStatus, 1)
                .orderByAsc(Comment::getCreateTime, Comment::getCommentId);
        Page<Comment> results =commentMapper.selectPage(new Page<Comment>(page,20),wrapper);
        /*
        * 分离出查询出的评论者的Id
        * */
        Set<Integer>commentId=results.getRecords().stream()
                .map(Comment::getAuthorId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        /*
         * 根据评论作者去查询对应的作者信息
         * */
        Map<Integer, User> authors = commentId.isEmpty()
                ? Map.of()
                : userMapper.selectList(new LambdaQueryWrapper<User>()
                        .select(User::getUserId, User::getUsername, User::getAvatar)
                        .in(User::getUserId, commentId))
                .stream()
                .collect(Collectors.toMap(User::getUserId, Function.identity()));

        //流式处理，返回结果
        return results.convert(
                comment -> {
                    GetPostCommentsVo vo=new GetPostCommentsVo();
                    BeanUtils.copyProperties(comment, vo);
                    User user = comment.getAuthorId() == null
                            ? null : authors.get(comment.getAuthorId());
                    PostAuthorVo author = new PostAuthorVo();
                    author.setUserId(comment.getAuthorId());
                    if (user != null) {
                        author.setUsername(user.getUsername());
                        author.setAvatar(user.getAvatar());
                    } else {
                        author.setUsername("未知用户");
                        author.setAvatar(DefaultAvatarUtils.USER_DEFAULT_AVATAR);
                    }
                    vo.setCanDelete(userId != null && userId.equals(comment.getAuthorId()));
                    vo.setAuthor(author);
                    return vo;
                }
        );
    }

    @Transactional
    public void deleteComment(LoginUser loginUser, Integer postId, Integer commentId) {
        Integer userId=loginUser==null?null:loginUser.userId();
        if(userId==null||userId<=0||postId==null||postId<=0||commentId==null||commentId<=0){
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
        Post post= postMapper.selectById(postId);
        if (post == null) {
            throw new BusinessException(ErrorCode.POST_NOT_FOUND);
        }

        boolean isPostAuthor = userId.equals(post.getAuthorId());
        boolean canReadPost = Integer.valueOf(1).equals(post.getStatus())
                || (Integer.valueOf(2).equals(post.getStatus()) && isPostAuthor);

        if (!canReadPost) {
            throw new BusinessException(ErrorCode.POST_NOT_FOUND);
        }
        Comment comment=commentMapper.selectById(commentId);
        if(comment==null||!Integer.valueOf(1).equals(comment.getStatus())){
            throw new BusinessException(ErrorCode.COMMENT_NOT_FOUND);
        }
        if(userId.equals(comment.getAuthorId())&&postId.equals(comment.getPostId())){
            // 先写帖子、再写评论；SQL 还会按当前状态重新检查帖子可见范围。
            int countRows = postMapper.decrementCommentCount(postId, userId);
            int rows=commentMapper.delete(new LambdaQueryWrapper<Comment>()
                    .eq(Comment::getCommentId, commentId)
                    .eq(Comment::getPostId, postId)
                    .eq(Comment::getAuthorId, userId)
                    .eq(Comment::getStatus, 1));

            if(rows==0){
                throw new BusinessException(ErrorCode.COMMENT_NOT_FOUND);
            }
            if(rows!=1){
                throw new BusinessException(ErrorCode.INTERNAL_ERROR);
            }
            // 即使计数未更新也检查实际删除结果：并发已删除返回404，其他不一致回滚。
            if (countRows != 1) {
                throw new BusinessException(ErrorCode.UPDATE_FAILED);
            }
        }
        else{
            throw new BusinessException(ErrorCode.NO_PERMISSION);
        }
    }
}
