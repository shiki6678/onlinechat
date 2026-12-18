package org.example.onlinechat.post.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.post.mapper.PostLikeMapper;
import org.example.onlinechat.post.pojo.entity.Post;
import org.example.onlinechat.post.pojo.entity.PostLike;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PostListLikeServiceTests {
    @Test
    void guestsInvalidSessionsAndEmptyPagesSkipLookup() {
        var mapper = mock(PostLikeMapper.class);
        var service = new PostListLikeService(mapper);
        var post = new Post(); post.setPostId(12);
        for (var viewer : new LoginUser[]{null, new LoginUser(null), new LoginUser(0)}) {
            assertTrue(service.likedIds(List.of(post), viewer).isEmpty());
            assertFalse(service.signedIn(viewer));
        }
        assertTrue(service.likedIds(List.of(), new LoginUser(3)).isEmpty());
        verifyNoInteractions(mapper);
    }

    @Test
    void pageUsesOneQueryScopedToViewerAndActiveLikes() {
        var assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "likes");
        assistant.setCurrentNamespace("likes");
        TableInfoHelper.initTableInfo(assistant, PostLike.class);
        var mapper = mock(PostLikeMapper.class);
        var service = new PostListLikeService(mapper);
        var a = new Post(); a.setPostId(12);
        var b = new Post(); b.setPostId(13);
        when(mapper.selectList(any())).thenAnswer(call -> {
            LambdaQueryWrapper<PostLike> query = call.getArgument(0);
            String sql = query.getSqlSegment();
            assertTrue(sql.contains("user_id ="));
            assertTrue(sql.contains("status ="));
            assertTrue(sql.contains("post_id IN"));
            assertEquals("post_id", query.getSqlSelect());
            var values = query.getParamNameValuePairs().values();
            assertTrue(values.containsAll(List.of(3, 1, 12, 13)));
            var liked = new PostLike(); liked.setPostId(13);
            return List.of(liked);
        });
        assertEquals(Set.of(13), service.likedIds(List.of(a, b), new LoginUser(3)));
        verify(mapper, times(1)).selectList(any());
    }
}
