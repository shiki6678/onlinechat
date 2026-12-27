package org.example.onlinechat.post.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.bar.service.BarAccessService;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.utils.ContentVisibility;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.config.DefaultAvatarUtils;
import org.example.onlinechat.notification.service.NotificationService;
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
    private final NotificationService notificationService;
    private final BarMapper barMapper;
    private final BarAccessService access;

    @Transactional
    public CreateCommentVo createComment(LoginUser loginUser,
                                         Integer postId,
                                         CreateCommentDto createCommentDto) {
        Integer userId = loginUser == null ? null : loginUser.userId();
        if (userId == null || userId <= 0 || postId == null || postId <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
        // 发评论只允许公开帖，即使是作者也不能在隐藏帖下发言。
        Post post = requirePostForWrite(postId, null, userId);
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
        sendCommentNotification(comment, post.getAuthorId());
        CreateCommentVo vo = new CreateCommentVo();
        BeanUtils.copyProperties(comment, vo);
        return vo;
    }

    private void fillReplyInfo(Comment comment, Integer parentId) {
        Comment target = commentMapper.selectForUpdate(parentId);
        if (!ContentVisibility.isCommentVisible(target) || !comment.getPostId().equals(target.getPostId())) {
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

    private void sendCommentNotification(Comment comment, Integer postAuthorId) {
        if (comment.getRootId() == null) {
            notificationService.notifyPostComment(comment.getAuthorId(), postAuthorId,
                    comment.getPostId(), comment.getCommentId());
            return;
        }
        notificationService.notifyCommentReply(comment.getAuthorId(), comment.getReplyUserId(),
                comment.getPostId(), comment.getCommentId(), comment.getRootId());
    }

    private void validatePage(Integer page, Integer postId) {
        if (postId == null || postId <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "帖子 ID 不正确");
        }
        if (page == null || page < 1) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "页数信息错误");
        }
    }

    private Post requireReadablePost(Integer postId, Integer userId) {
        var query = userId == null ? PostListQuery.publicPosts(null) : PostListQuery.readableBy(userId);
        Post post = postMapper.selectOne(query.eq(Post::getPostId, postId)
                .select(Post::getStatus, Post::getBarId, Post::getAuthorId));
        if (post == null) {
            throw new BusinessException(ErrorCode.POST_NOT_FOUND);
        }
        return post;
    }

    private Post requirePostForWrite(Integer postId, Integer hiddenAuthorId, int actorId) {
        Post post = requireReadablePost(postId, hiddenAuthorId);
        // 与帖子写入保持一致，先锁吧，再由计数 SQL 校验并锁定帖子。
        if (!Integer.valueOf(1).equals(barMapper.readStatusForShare(post.getBarId()))) {
            throw new BusinessException(ErrorCode.POST_NOT_FOUND);
        }
        access.requireWrite(post.getBarId(), actorId);
        return post;
    }

    // 列表和展开回复共用同一组条件，分页总数也按此规则计算。
    private LambdaQueryWrapper<Comment> readableRoots(Integer postId) {
        return new LambdaQueryWrapper<Comment>()
                .eq(Comment::getPostId, postId)
                .isNull(Comment::getRootId)
                .and(q -> q.eq(Comment::getStatus, 1).eq(Comment::getModerationStatus, 1)
                        .or(placeholder -> placeholder.gt(Comment::getReplyCount, 0)
                                .and(p -> p.eq(Comment::getStatus, 2).or().eq(Comment::getModerationStatus, 0))));
    }

    // 每页 20 条一级评论，每条附带最早的 3 条有效回复。
    @Transactional(readOnly = true)
    public IPage<GetPostCommentsVo> getPostComments(Integer page, Integer postId, LoginUser loginUser) {
        validatePage(page, postId);
        Integer userId = loginUser == null ? null : loginUser.userId();
        Post post = requireReadablePost(postId, userId);
        Page<Comment> results = commentMapper.selectPage(new Page<>(page, 20), readableRoots(postId)
                .select(Comment::getCommentId, Comment::getPostId, Comment::getAuthorId, Comment::getContent,
                        Comment::getCreateTime, Comment::getReplyCount, Comment::getStatus, Comment::getModerationStatus)
                .orderByAsc(Comment::getCreateTime, Comment::getCommentId));

        List<Comment> roots = results.getRecords();
        List<Integer> rootIds = roots.stream()
                .filter(root -> root.getReplyCount() > 0)
                .map(Comment::getCommentId)
                .toList();
        List<Comment> replies = rootIds.isEmpty() ? List.of() : commentMapper.selectReplyPreview(postId, rootIds);
        CommentView view = buildCommentView(post, userId, roots, replies);
        Map<Integer, List<ReplyCommentVo>> previews = replies.stream()
                .collect(Collectors.groupingBy(Comment::getRootId,
                        Collectors.mapping(reply -> buildReplyVo(reply, view), Collectors.toList())));

        return results.convert(root -> {
            GetPostCommentsVo vo = new GetPostCommentsVo();
            vo.setCommentId(root.getCommentId());
            vo.setPostId(root.getPostId());
            vo.setReplyCount(root.getReplyCount());
            vo.setReplies(previews.getOrDefault(root.getCommentId(), List.of()));
            boolean deleted = view.placeholders().contains(root.getCommentId());
            vo.setDeleted(deleted);
            vo.setCanReply(view.canReply(root.getCommentId()));
            vo.setCanDelete(!deleted && view.isAuthor(root));
            // 占位只返回定位、计数和回复信息，不复制原文、作者和发布时间。
            if (!deleted) {
                vo.setContent(root.getContent());
                vo.setCreateTime(root.getCreateTime());
                vo.setAuthorId(root.getAuthorId());
                vo.setAuthor(buildAuthor(root.getAuthorId(), view.users()));
            }
            return vo;
        });
    }

    @Transactional(readOnly = true)
    public IPage<ReplyCommentVo> getReplies(Integer page, Integer postId, Integer rootId, LoginUser loginUser) {
        validatePage(page, postId);
        if (rootId == null || rootId <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "评论 ID 不正确");
        }
        Integer userId = loginUser == null ? null : loginUser.userId();
        Post post = requireReadablePost(postId, userId);
        Comment root = commentMapper.selectOne(readableRoots(postId)
                .select(Comment::getCommentId, Comment::getStatus, Comment::getModerationStatus, Comment::getReplyCount)
                .eq(Comment::getCommentId, rootId));
        if (root == null) {
            throw new BusinessException(ErrorCode.COMMENT_NOT_FOUND);
        }

        Page<Comment> results = commentMapper.selectPage(new Page<>(page, 20),
                new LambdaQueryWrapper<Comment>()
                        .eq(Comment::getPostId, postId)
                        .eq(Comment::getRootId, rootId)
                        .eq(Comment::getStatus, 1)
                        .eq(Comment::getModerationStatus, 1)
                        .orderByAsc(Comment::getCreateTime, Comment::getCommentId));
        CommentView view = buildCommentView(post, userId, List.of(root), results.getRecords());
        return results.convert(reply -> buildReplyVo(reply, view));
    }

    private record CommentView(Integer userId, boolean publicPost, Set<Integer> placeholders,
                               Set<Integer> hiddenTargets, Map<Integer, User> users) {
        boolean canReply(Integer rootId) {
            return userId != null && publicPost && !placeholders.contains(rootId);
        }

        boolean isAuthor(Comment comment) {
            return userId != null && userId.equals(comment.getAuthorId());
        }
    }

    private CommentView buildCommentView(Post post, Integer userId, List<Comment> roots, List<Comment> replies) {
        Set<Integer> placeholders = new HashSet<>();
        Set<Integer> userIds = new HashSet<>();
        for (Comment root : roots) {
            if (ContentVisibility.isRootPlaceholder(root)) {
                placeholders.add(root.getCommentId());
            } else if (root.getAuthorId() != null) {
                userIds.add(root.getAuthorId());
            }
        }
        Set<Integer> hiddenTargets = hiddenReplyTargets(placeholders, replies);
        for (Comment reply : replies) {
            userIds.add(reply.getAuthorId());
            if (!hiddenTargets.contains(reply.getParentId())) {
                userIds.add(reply.getReplyUserId());
            }
        }
        userIds.remove(null);
        return new CommentView(userId, Integer.valueOf(1).equals(post.getStatus()), placeholders,
                hiddenTargets, loadCommentUsers(userIds));
    }

    // 直接回复占位楼层或已屏蔽的二级评论时，不返回被回复人的资料。跨页目标一次批量查询。
    private Set<Integer> hiddenReplyTargets(Set<Integer> placeholders, List<Comment> replies) {
        Set<Integer> hidden = new HashSet<>(placeholders);
        Set<Integer> parentIds = replies.stream()
                .filter(reply -> reply.getParentId() != null && !reply.getParentId().equals(reply.getRootId()))
                .map(Comment::getParentId)
                .collect(Collectors.toSet());
        if (!parentIds.isEmpty()) {
            commentMapper.selectList(new LambdaQueryWrapper<Comment>()
                            .select(Comment::getCommentId)
                            .in(Comment::getCommentId, parentIds)
                            .eq(Comment::getModerationStatus, 0))
                    .forEach(parent -> hidden.add(parent.getCommentId()));
        }
        return hidden;
    }

    private Map<Integer, User> loadCommentUsers(Set<Integer> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return userMapper.selectList(new LambdaQueryWrapper<User>()
                        .select(User::getUserId, User::getUsername, User::getAvatar)
                        .in(User::getUserId, userIds))
                .stream()
                .collect(Collectors.toMap(User::getUserId, Function.identity()));
    }

    private ReplyCommentVo buildReplyVo(Comment reply, CommentView view) {
        ReplyCommentVo vo = new ReplyCommentVo();
        BeanUtils.copyProperties(reply, vo);
        vo.setAuthor(buildAuthor(reply.getAuthorId(), view.users()));
        if (!view.hiddenTargets().contains(reply.getParentId()) && reply.getReplyUserId() != null) {
            vo.setReplyUser(buildAuthor(reply.getReplyUserId(), view.users()));
        }
        vo.setCanReply(view.canReply(reply.getRootId()));
        vo.setCanDelete(view.isAuthor(reply));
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
        Integer userId = loginUser == null ? null : loginUser.userId();
        if (userId == null || userId <= 0 || postId == null || postId <= 0 || commentId == null || commentId <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
        requirePostForWrite(postId, userId, userId);
        requireDeletableComment(commentMapper.selectById(commentId), postId, userId);

        // 与创建流程一样先锁帖子，再读取评论的最新状态，避免使用等待期间过期的回复数。
        int countRows = postMapper.decrementCommentCount(postId, userId);
        Comment comment = commentMapper.selectForUpdate(commentId);
        requireDeletableComment(comment, postId, userId);
        if (countRows != 1) {
            throw new BusinessException(ErrorCode.UPDATE_FAILED);
        }
        if (comment.getRootId() == null) {
            deleteRootComment(comment);
        } else {
            deleteReplyComment(comment);
        }
    }

    private void requireDeletableComment(Comment comment, Integer postId, Integer userId) {
        if (!ContentVisibility.isCommentVisible(comment)) {
            throw new BusinessException(ErrorCode.COMMENT_NOT_FOUND);
        }
        if (!postId.equals(comment.getPostId()) || !userId.equals(comment.getAuthorId())) {
            throw new BusinessException(ErrorCode.NO_PERMISSION);
        }
    }

    // reply_count 只统计有效回复，仍有被屏蔽的回复时保留根记录，供解封后恢复讨论。
    private boolean hasBlockedReplies(Integer postId, Integer rootId) {
        return commentMapper.selectOne(new LambdaQueryWrapper<Comment>()
                .select(Comment::getCommentId)
                .eq(Comment::getPostId, postId)
                .eq(Comment::getRootId, rootId)
                .eq(Comment::getModerationStatus, 0)
                .last("LIMIT 1 FOR UPDATE")) != null;
    }

    private void deleteRootComment(Comment root) {
        if (root.getReplyCount() == 0 && !hasBlockedReplies(root.getPostId(), root.getCommentId())) {
            deleteActiveComment(root);
            return;
        }
        // 仍有回复时保留根记录，供其他用户查看和删除自己的回复。
        int rows = commentMapper.update(null, new LambdaUpdateWrapper<Comment>()
                .eq(Comment::getCommentId, root.getCommentId())
                .eq(Comment::getPostId, root.getPostId())
                .eq(Comment::getAuthorId, root.getAuthorId())
                .eq(Comment::getStatus, 1)
                .eq(Comment::getModerationStatus, 1)
                .isNull(Comment::getRootId)
                .eq(Comment::getReplyCount, root.getReplyCount())
                .set(Comment::getStatus, 2));
        if (rows != 1) {
            throw new BusinessException(ErrorCode.UPDATE_FAILED);
        }
    }

    private void deleteReplyComment(Comment reply) {
        deleteActiveComment(reply);
        if (commentMapper.decrementReplyCount(reply.getRootId(), reply.getPostId()) != 1) {
            throw new BusinessException(ErrorCode.UPDATE_FAILED);
        }
        // 仅清理作者已删除且没有任何回复的占位，管理屏蔽的楼层必须保留。
        if (hasBlockedReplies(reply.getPostId(), reply.getRootId())) return;
        commentMapper.delete(new LambdaQueryWrapper<Comment>()
                .eq(Comment::getCommentId, reply.getRootId())
                .eq(Comment::getPostId, reply.getPostId())
                .isNull(Comment::getRootId)
                .eq(Comment::getStatus, 2)
                .eq(Comment::getModerationStatus, 1)
                .eq(Comment::getReplyCount, 0));
    }

    private void deleteActiveComment(Comment comment) {
        LambdaQueryWrapper<Comment> wrapper = new LambdaQueryWrapper<Comment>()
                .eq(Comment::getCommentId, comment.getCommentId())
                .eq(Comment::getPostId, comment.getPostId())
                .eq(Comment::getAuthorId, comment.getAuthorId())
                .eq(Comment::getStatus, 1)
                .eq(Comment::getModerationStatus, 1);
        if (comment.getRootId() == null) {
            wrapper.isNull(Comment::getRootId).eq(Comment::getReplyCount, 0);
        } else {
            wrapper.eq(Comment::getRootId, comment.getRootId());
        }
        if (commentMapper.delete(wrapper) != 1) {
            throw new BusinessException(ErrorCode.COMMENT_NOT_FOUND);
        }
    }

}
