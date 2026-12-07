package org.example.onlinechat.post.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.post.pojo.entity.Post;
import org.example.onlinechat.post.pojo.vo.GetBarPostsVo;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class BarPostService {
    private final BarMapper barMapper;
    private final PostMapper postMapper;
    public IPage<GetBarPostsVo> getBarPosts(Integer barId, Integer page)
    {
         /*
          *配置分页查询，先配置MyBaits_plus配置项,位置config/MybatisPlusConfig
         * */
        if(barId==null||barId<=0){
            throw new BusinessException(
                    ErrorCode.VALIDATION_FAILED, "吧不存在");
        }
        if(page<1){
            throw new BusinessException(
                    ErrorCode.VALIDATION_FAILED, "页数信息错误");
        }

        if(barMapper.selectById(barId)==null){
            throw new BusinessException(ErrorCode.BAR_NOT_FOUND);
        }
        LambdaQueryWrapper<Post> wrapper=new LambdaQueryWrapper<>();
        /*
        * 配置查询规则:
        * 先指定查询字段:Post下的postId,barId,authorId,title,createTime
        * 再指定匹配规则和排序规则:按创建时间降序排序，时间相同按PostId降序
        * */
        wrapper.select(
                Post::getPostId,
                Post::getBarId,
                Post::getAuthorId,
                Post::getTitle,
                Post::getCreateTime
                )
                .eq(Post::getBarId, barId)
                .eq(Post::getStatus, 1)
                .orderByDesc(Post::getCreateTime, Post::getPostId);

        Page<Post> result=postMapper.selectPage(
                new Page<Post>(page,20),
                wrapper
        );//分页查询
        /*
        * 流式处理数据，返回集合
        * */
        return result.convert(
                post->{
                    GetBarPostsVo vo = new GetBarPostsVo();
                    BeanUtils.copyProperties(post, vo);
                    return vo;
                }

        );
    }
}
