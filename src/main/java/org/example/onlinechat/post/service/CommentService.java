package org.example.onlinechat.post.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.sun.xml.bind.v2.TODO;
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
import org.example.onlinechat.post.pojo.vo.ReplyCommentVo;
import org.example.onlinechat.user.mapper.UserMapper;
import org.example.onlinechat.user.pojo.entity.User;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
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
        Integer userId = loginUser == null ? null : loginUser.userId();
        if (userId == null || userId <= 0 || postId == null || postId <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
        // 先更新公开帖计数，再更新一级评论，任一步失败均回滚。
        if (postMapper.incrementCommentCount(postId) != 1) {
            throw new BusinessException(ErrorCode.POST_NOT_FOUND);
        }
        Comment comment = new Comment();
        comment.setContent(createCommentDto.getContent());
        comment.setAuthorId(userId);
        comment.setPostId(postId);
        comment.setStatus(1);
        comment.setCreateTime(LocalDateTime.now());
        if (createCommentDto.getParentId() != null) {
            fillReplyInfo(comment, createCommentDto.getParentId());
        }
        if (commentMapper.insert(comment) != 1) {
            throw new BusinessException(ErrorCode.CREATE_FAILED);
        }
        CreateCommentVo vo = new CreateCommentVo();
        BeanUtils.copyProperties(comment, vo);
        return vo;
    }

    private void fillReplyInfo(Comment comment, Integer parentId) {
        Comment target = commentMapper.selectById(parentId);
        if (target == null || !comment.getPostId().equals(target.getPostId())
                || !Integer.valueOf(1).equals(target.getStatus())) {
            throw new BusinessException(ErrorCode.COMMENT_NOT_FOUND);
        }
        // 回复二级评论时保留直接回复对象，计数仍归属同一条一级评论。
        Integer rootId = target.getRootId() == null ? target.getCommentId() : target.getRootId();
        if (commentMapper.incrementReplyCount(rootId, comment.getPostId()) != 1) {
            throw new BusinessException(ErrorCode.COMMENT_NOT_FOUND);
        }
        comment.setRootId(rootId);
        comment.setParentId(parentId);
        comment.setReplyUserId(target.getAuthorId());
    }

    private void validatePage(Integer page, Integer postId) {
        if (postId == null || postId <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "帖子 ID 不正确");
        }
        if (page == null || page < 1) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "页数信息错误");
        }
    }

    private void requireReadablePost(Integer postId, Integer userId) {
        Post post = postMapper.selectById(postId);
        if (post == null) {
            throw new BusinessException(ErrorCode.POST_NOT_FOUND);
        }
        boolean isAuthor = userId != null && userId.equals(post.getAuthorId());
        boolean canRead = Integer.valueOf(1).equals(post.getStatus())
                || (Integer.valueOf(2).equals(post.getStatus()) && isAuthor);
        if (!canRead) {
            throw new BusinessException(ErrorCode.POST_NOT_FOUND);
        }
    }

    // 每页 20 条一级评论，每条附带最早的 3 条有效回复。
    public IPage<GetPostCommentsVo> getPostComments(Integer page, Integer postId, LoginUser loginUser) {
        validatePage(page, postId);
        Integer userId = loginUser == null ? null : loginUser.userId();
        requireReadablePost(postId, userId);
        LambdaQueryWrapper<Comment> wrapper = new LambdaQueryWrapper<>();
        wrapper.select(
                Comment::getCommentId,
                Comment::getPostId,
                Comment::getAuthorId,
                Comment::getContent,
                Comment::getCreateTime,
                Comment::getReplyCount
                ).eq(Comment::getPostId, postId)
                .eq(Comment::getStatus, 1)
                .isNull(Comment::getRootId)
                .orderByAsc(Comment::getCreateTime, Comment::getCommentId);

        /*
        * 每次先查询20页
        * */
        Page<Comment> results = commentMapper.selectPage(new Page<>(page, 20), wrapper);

        /*
        * 得到评论的根id--即一级评论的commentId
        * */
        List<Comment> roots = results.getRecords();
        List<Integer> rootIds = roots.stream()
                .filter(root -> root.getReplyCount() > 0)
                .map(Comment::getCommentId)
                .toList();

        /*
        * 根据根评论查询对应的二级评论信息
        * */
        List<Comment> replies = rootIds.isEmpty() ? List.of() : commentMapper.selectReplyPreview(postId, rootIds);
        //根据查到的二级评论信息再去查询一级和二级对应作者信息
        Map<Integer, User> users = loadCommentUsers(roots, replies);

        Map<Integer, List<ReplyCommentVo>> previews = replies.stream()
                .collect(Collectors.groupingBy(Comment::getRootId,
                        Collectors.mapping(reply -> buildReplyVo(reply, users, userId), Collectors.toList())));

        return results.convert(comment -> {
            GetPostCommentsVo vo = new GetPostCommentsVo();
            BeanUtils.copyProperties(comment, vo);
            vo.setAuthor(buildAuthor(comment.getAuthorId(), users));
            vo.setCanDelete(userId != null && userId.equals(comment.getAuthorId()));
            vo.setReplies(previews.getOrDefault(comment.getCommentId(), List.of()));
            return vo;
        });
    }

    public IPage<ReplyCommentVo> getReplies(Integer page, Integer postId, Integer rootId, LoginUser loginUser) {
        validatePage(page, postId);
        if (rootId == null || rootId <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "评论 ID 不正确");
        }
        Integer userId = loginUser == null ? null : loginUser.userId();
        requireReadablePost(postId, userId);
        Comment root = commentMapper.selectById(rootId);
        if (root == null || !postId.equals(root.getPostId()) || root.getRootId() != null
                || !Integer.valueOf(1).equals(root.getStatus())) {
            throw new BusinessException(ErrorCode.COMMENT_NOT_FOUND);
        }

        Page<Comment> results = commentMapper.selectPage(new Page<>(page, 20),
                new LambdaQueryWrapper<Comment>()
                        .eq(Comment::getPostId, postId)
                        .eq(Comment::getRootId, rootId)
                        .eq(Comment::getStatus, 1)
                        .orderByAsc(Comment::getCreateTime, Comment::getCommentId));
        Map<Integer, User> users = loadCommentUsers(List.of(), results.getRecords());
        return results.convert(reply -> buildReplyVo(reply, users, userId));
    }

    private Map<Integer, User> loadCommentUsers(List<Comment> roots, List<Comment> replies) {
        Set<Integer> userIds = new HashSet<>();
        roots.forEach(root -> userIds.add(root.getAuthorId()));
        replies.forEach(reply -> {
            userIds.add(reply.getAuthorId());
            userIds.add(reply.getReplyUserId());
        });
        userIds.remove(null);
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return userMapper.selectList(new LambdaQueryWrapper<User>()
                        .select(User::getUserId, User::getUsername, User::getAvatar)
                        .in(User::getUserId, userIds))
                .stream()
                .collect(Collectors.toMap(User::getUserId, Function.identity()));
    }

    private ReplyCommentVo buildReplyVo(Comment reply, Map<Integer, User> users, Integer userId) {
        ReplyCommentVo vo = new ReplyCommentVo();
        BeanUtils.copyProperties(reply, vo);
        vo.setAuthor(buildAuthor(reply.getAuthorId(), users));
        vo.setReplyUser(buildAuthor(reply.getReplyUserId(), users));
        vo.setCanDelete(userId != null && userId.equals(reply.getAuthorId()));
        return vo;
    }

    private PostAuthorVo buildAuthor(Integer authorId, Map<Integer, User> users) {
        User user = users.get(authorId);
        PostAuthorVo author = new PostAuthorVo();
        author.setUserId(authorId);
        author.setUsername(user == null ? "未知用户" : user.getUsername());
        author.setAvatar(user == null ? DefaultAvatarUtils.USER_DEFAULT_AVATAR : user.getAvatar());
        return author;
    }






    @Transactional
    public void deleteComment(LoginUser loginUser, Integer postId, Integer commentId) {
        Integer userId=loginUser==null?null:loginUser.userId();
        if(userId==null||userId<=0||postId==null||postId<=0||commentId==null||commentId<=0){
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
        requireReadablePost(postId, userId);
        Comment comment=commentMapper.selectById(commentId);
        if(comment==null||!Integer.valueOf(1).equals(comment.getStatus())){
            throw new BusinessException(ErrorCode.COMMENT_NOT_FOUND);
        }
        if(userId.equals(comment.getAuthorId())&&postId.equals(comment.getPostId())){
            // 先写帖子、再写评论；SQL 还会按当前状态重新检查帖子可见范围。
            int countRows = postMapper.decrementCommentCount(postId, userId);
            if (Integer.valueOf(0).equals(comment.getReplyCount())) {
                int rows=commentMapper.delete(new LambdaQueryWrapper<Comment>()
                        .eq(Comment::getCommentId, commentId)
                        .eq(Comment::getPostId, postId)
                        .eq(Comment::getAuthorId, userId)
                        .eq(Comment::getStatus, 1)
                        .isNull(Comment::getRootId)
                        .eq(Comment::getReplyCount, 0));

                if(rows==0){
                    throw new BusinessException(ErrorCode.COMMENT_NOT_FOUND);
                }
                if(rows!=1){
                    throw new BusinessException(ErrorCode.INTERNAL_ERROR);
                }
            } else {
                int rows = commentMapper.update(null, new LambdaUpdateWrapper<Comment>()
                        .eq(Comment::getCommentId, commentId)
                        .eq(Comment::getPostId, postId)
                        .eq(Comment::getAuthorId, userId)
                        .eq(Comment::getStatus, 1)
                        .isNull(Comment::getRootId)
                        .gt(Comment::getReplyCount, 0)
                        .set(Comment::getStatus, 2));
                if (rows != 1) {
                    throw new BusinessException(ErrorCode.UPDATE_FAILED);
                }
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
