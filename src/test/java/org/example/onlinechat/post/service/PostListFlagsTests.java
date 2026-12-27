package org.example.onlinechat.post.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.bar.pojo.entity.Bar;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.post.mapper.PostLikeMapper;
import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.post.pojo.entity.Post;
import org.example.onlinechat.post.pojo.entity.PostLike;
import org.example.onlinechat.search.service.SearchService;
import org.example.onlinechat.user.mapper.UserMapper;
import org.example.onlinechat.user.pojo.entity.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.BeanWrapperImpl;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PostListFlagsTests {
    @Test
    void allFourListsReturnViewerFlagsAndHiddenOwnerCannotLike() {
        var posts = mock(PostMapper.class);
        var bars = mock(BarMapper.class);
        var users = mock(UserMapper.class);
        var likes = mock(PostLikeMapper.class);
        var helper = new PostListLikeService(likes);
        var user = new User(); user.setStatus(1);
        when(users.selectById(3)).thenReturn(user);
        var visibleBar = new Bar();
        visibleBar.setStatus(1);
        when(bars.selectById(7)).thenReturn(visibleBar);
        when(users.selectList(any())).thenReturn(List.of());
        when(bars.selectList(any())).thenReturn(List.of());
        var post = new Post(); post.setPostId(12); post.setAuthorId(3); post.setBarId(7); post.setStatus(1);
        when(posts.selectPage(any(), any())).thenAnswer(call -> {
            Page<Post> page = call.getArgument(0); page.setRecords(List.of(post)); return page;
        });
        var liked = new PostLike(); liked.setPostId(12);
        when(likes.selectList(any())).thenReturn(List.of(liked));
        var bar = new BarPostService(bars, posts, users, helper, org.mockito.Mockito.mock(org.example.onlinechat.bar.service.BarAccessService.class));
        var profile = new UserPostService(users, posts, bars, helper);
        var recommend = new RecommendService(posts, users, bars, helper);
        var search = new SearchService(posts, users, bars, helper);
        var viewer = new LoginUser(3);
        for (Object vo : List.of(
                bar.getBarPosts(7, 1, viewer).getRecords().getFirst(),
                profile.getUserPosts(3, 1, viewer).getRecords().getFirst(),
                recommend.getRecommend(1, "hot", viewer).getRecords().getFirst(),
                recommend.getRecommend(1, "latest", viewer).getRecords().getFirst(),
                search.getPostSearch("test", 1, viewer).getRecords().getFirst())) {
            var bean = new BeanWrapperImpl(vo);
            assertEquals(true, bean.getPropertyValue("liked"));
            assertEquals(true, bean.getPropertyValue("canLike"));
        }
        verify(likes, times(5)).selectList(any());
        clearInvocations(likes);
        for (String sort : List.of("hot", "latest")) {
            var guest = recommend.getRecommend(1, sort, null).getRecords().getFirst();
            assertFalse(guest.getLiked());
            assertFalse(guest.getCanLike());
        }
        verifyNoInteractions(likes);
        post.setStatus(2);
        var hidden = profile.getUserPosts(3, 1, viewer).getRecords().getFirst();
        assertTrue(hidden.getLiked()); assertFalse(hidden.getCanLike());
    }
}
