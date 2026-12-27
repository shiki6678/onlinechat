package org.example.onlinechat.post.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;

import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.bar.pojo.entity.Bar;
import org.example.onlinechat.bar.service.BarAccessService;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.config.DefaultAvatarUtils;
import org.example.onlinechat.post.mapper.CommentMapper;
import org.example.onlinechat.post.mapper.PostLikeMapper;
import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.post.pojo.dto.CreatePostDto;
import org.example.onlinechat.post.pojo.dto.EditPostDto;
import org.example.onlinechat.post.pojo.entity.Comment;
import org.example.onlinechat.post.pojo.entity.Post;
import org.example.onlinechat.post.pojo.vo.CreatePostVo;
import org.example.onlinechat.post.pojo.vo.GetPostDetailVo;
import org.example.onlinechat.post.pojo.vo.PostAuthorVo;
import org.example.onlinechat.user.mapper.UserMapper;
import org.example.onlinechat.user.pojo.entity.User;

import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PostService {
    private final PostMapper postMapper;
    private final BarMapper barMapper;
    private final UserMapper userMapper;
    private final CommentMapper commentMapper;
    private final PostLikeMapper postLikeMapper;
    private final BarAccessService access;

    private Post requireNormalPost(Integer postId) {
        Post post = postMapper.selectById(postId);
        if (post == null || !Integer.valueOf(1).equals(post.getModerationStatus())
                || !(Integer.valueOf(1).equals(post.getStatus()) || Integer.valueOf(2).equals(post.getStatus()))) {
            throw new BusinessException(ErrorCode.POST_NOT_FOUND);
        }
        return post;
    }

    // 在写事务中持有吧共享锁，避免校验通过后吧被屏蔽。帖子管理状态由写 SQL 再次校验。
    private Post requireWritablePost(Integer postId, int userId) {
        Post post = requireNormalPost(postId);
        if (!Integer.valueOf(1).equals(barMapper.readStatusForShare(post.getBarId()))) {
            throw new BusinessException(ErrorCode.POST_NOT_FOUND);
        }
        access.requireWrite(post.getBarId(), userId);
        return post;
    }

    @Transactional
    public void editPost(Integer postId, EditPostDto dto, LoginUser loginUser) {
        Integer userId = loginUser == null ? null : loginUser.userId();
        if (userId == null) throw new BusinessException(ErrorCode.AUTH_REQUIRED);
        if (userId <= 0 || postId == null || postId <= 0 || dto == null ||
                dto.getTitle() == null || dto.getTitle().isBlank() || dto.getTitle().length() > 30 ||
                dto.getContent() == null || dto.getContent().isBlank() || dto.getContent().length() > 1000) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
        Post post = requireWritablePost(postId, userId);
        if (!userId.equals(post.getAuthorId())) {
            if (Integer.valueOf(2).equals(post.getStatus())) {
                throw new BusinessException(ErrorCode.POST_NOT_FOUND);
            }
            throw new BusinessException(ErrorCode.NO_PERMISSION);
        }
        if (postMapper.editContent(postId, userId, dto.getTitle(), dto.getContent()) != 1) {
            throw new BusinessException(ErrorCode.POST_STATE_CONFLICT);
        }
    }

    @Transactional
    public CreatePostVo createPost(CreatePostDto dto, Integer userId) {
        if (!Integer.valueOf(1).equals(barMapper.readStatusForShare(dto.getBarId()))) {
            throw new BusinessException(ErrorCode.BAR_NOT_FOUND);
        }
        access.requireWrite(dto.getBarId(), userId);
        Post post = new Post();
        BeanUtils.copyProperties(dto, post);
        post.setAuthorId(userId);
        post.setCount(0L);
        if (postMapper.insert(post) != 1) {
            throw new BusinessException(ErrorCode.CREATE_POST_FAILED);
        }
        CreatePostVo result = new CreatePostVo();
        BeanUtils.copyProperties(post, result);
        return result;
    }

    @Transactional(readOnly = true)
    public GetPostDetailVo getPostDetail(Integer postId, LoginUser loginUser) {
        if (postId == null || postId <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
        Integer userId = loginUser == null ? null : loginUser.userId();
        Post post = requireNormalPost(postId);
        Bar bar = barMapper.selectById(post.getBarId());
        if (bar == null || !Integer.valueOf(1).equals(bar.getStatus())) {
            throw new BusinessException(ErrorCode.POST_NOT_FOUND);
        }
        access.requireRead(post.getBarId(), loginUser);
        boolean isSelf = userId != null && userId.equals(post.getAuthorId());
        boolean isPublic = Integer.valueOf(1).equals(post.getStatus());
        if (!isPublic &&
                !(isSelf && Integer.valueOf(2).equals(post.getStatus()))) {
            throw new BusinessException(ErrorCode.POST_NOT_FOUND);
        }

        GetPostDetailVo getPostDetail=new GetPostDetailVo();
        BeanUtils.copyProperties(post,getPostDetail);
        boolean signedIn = userId != null && userId > 0;
        getPostDetail.setLikeCount(post.getLikeCount() == null ? 0L : post.getLikeCount());
        getPostDetail.setLiked(signedIn && postLikeMapper.hasLiked(postId, userId));
        getPostDetail.setCanLike(signedIn && isPublic);
        getPostDetail.setCanManage(signedIn && (userId.equals(bar.getCreateId())
                || Integer.valueOf(1).equals(loginUser.role())));

        User user=userMapper.selectById(post.getAuthorId());
        PostAuthorVo author=new PostAuthorVo();
        author.setUserId(post.getAuthorId());
        if (user != null) {
            author.setUsername(user.getUsername());
            author.setAvatar(user.getAvatar());

        } else {
            author.setUsername("未知用户");
            author.setAvatar(DefaultAvatarUtils.USER_DEFAULT_AVATAR);

        }
        boolean canHide = isSelf
                && isPublic
                && user != null
                && Integer.valueOf(1).equals(user.getStatus());

        getPostDetail.setCanHide(canHide);
        getPostDetail.setCanRestore(isSelf && Integer.valueOf(2).equals(post.getStatus())
                && user != null && Integer.valueOf(1).equals(user.getStatus()));
        getPostDetail.setCanDelete(isSelf && user != null && Integer.valueOf(1).equals(user.getStatus()));
        // 已通过可见性校验，此处仅可能是公开帖或作者自己的隐藏帖。
        getPostDetail.setCanEdit(isSelf);
        getPostDetail.setAuthor(author);
        return getPostDetail;
    }

    @Transactional
    public void hidePost(Integer postId, LoginUser loginUser) {
        Integer userId = loginUser == null ? null : loginUser.userId();
        if (userId == null) {
            throw new BusinessException(ErrorCode.AUTH_REQUIRED);
        }
        if (postId == null || postId <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
        Post post = requireWritablePost(postId, userId);
        if (!Integer.valueOf(1).equals(post.getStatus())) {
            throw new BusinessException(ErrorCode.POST_NOT_FOUND);
        }
        if (!userId.equals(post.getAuthorId())) {
            throw new BusinessException(ErrorCode.NO_PERMISSION);
        }
        LambdaUpdateWrapper<Post> updateWrapper = Wrappers.<Post>lambdaUpdate()
                .set(Post::getStatus, 2)
                .eq(Post::getPostId, postId)
                .eq(Post::getAuthorId, userId)
                .eq(Post::getModerationStatus, 1)
                .eq(Post::getStatus, 1);

        int rows = postMapper.update(null, updateWrapper);
        if (rows != 1) {
            throw new BusinessException(ErrorCode.UPDATE_FAILED);
        }

    }

    @Transactional
    public void deletePost(Integer postId, LoginUser loginUser) {
        Integer userId = loginUser == null ? null : loginUser.userId();
        if (userId == null) {
            throw new BusinessException(ErrorCode.AUTH_REQUIRED);
        }
        if (postId == null || postId <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
        Post post = requireWritablePost(postId, userId);
        if (!userId.equals(post.getAuthorId())) {
            throw new BusinessException(ErrorCode.NO_PERMISSION);
        }

        // 永久删除按主键与会话作者限定，不使用状态更新或只按作者批量删除。
        int rows = postMapper.delete(new LambdaQueryWrapper<Post>()
                .eq(Post::getPostId, postId)
                .eq(Post::getAuthorId, userId)
                .eq(Post::getModerationStatus, 1)
                .in(Post::getStatus, 1, 2));
        if (rows == 0) {
            throw new BusinessException(ErrorCode.POST_NOT_FOUND);
        }
        if (rows != 1) {
            throw new BusinessException(ErrorCode.DELETE_POST_FAILED);
        }
        // 先删除父帖取得写锁，阻止新的计数更新；清理失败会把父帖删除一起回滚。
        // 当前数据库没有引用 post 的外键；以后增加外键时应同步使用级联或调整此顺序。
        commentMapper.delete(new LambdaQueryWrapper<Comment>().eq(Comment::getPostId,postId));
    }

    @Transactional
    public void restorePost(Integer postId, LoginUser loginUser) {
        Integer userId = loginUser == null ? null : loginUser.userId();
        if (userId == null) {
            throw new BusinessException(ErrorCode.AUTH_REQUIRED);
        }
        if (postId == null || postId <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
        Post post = requireWritablePost(postId, userId);
        if (!userId.equals(post.getAuthorId())) {
            throw new BusinessException(ErrorCode.NO_PERMISSION);
        }
        if (!Integer.valueOf(2).equals(post.getStatus())) {
            throw new BusinessException(ErrorCode.POST_STATE_CONFLICT);
        }

        // 必须仍是作者自己的隐藏帖；并发屏蔽或删除不能被恢复操作覆盖。
        int rows = postMapper.update(null, Wrappers.<Post>lambdaUpdate()
                .set(Post::getStatus, 1)
                .eq(Post::getPostId, postId)
                .eq(Post::getAuthorId, userId)
                .eq(Post::getModerationStatus, 1)
                .eq(Post::getStatus, 2));
        if (rows == 0) {
            throw new BusinessException(ErrorCode.POST_STATE_CONFLICT);
        }
        if (rows != 1) {
            throw new BusinessException(ErrorCode.UPDATE_FAILED);
        }
    }
}
