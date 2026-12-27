package org.example.onlinechat.bar.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.bar.mapper.BarFollowMapper;
import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.bar.pojo.dto.CreateBarDto;
import org.example.onlinechat.bar.pojo.entity.Bar;
import org.example.onlinechat.bar.pojo.entity.BarFollow;
import org.example.onlinechat.bar.pojo.vo.BarCountsVo;
import org.example.onlinechat.bar.pojo.vo.CreateBarVo;
import org.example.onlinechat.bar.pojo.vo.GetBarDetailVo;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.common.utils.ContentVisibility;
import org.example.onlinechat.user.mapper.UserMapper;
import org.example.onlinechat.user.pojo.entity.User;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.example.onlinechat.config.DefaultAvatarUtils.BAR_DEFAULT_AVATAR;

@Service
@RequiredArgsConstructor
public class BarService {
    private static final int PAGE_SIZE = 20;
    private final BarMapper barMapper;
    private final BarFollowService barFollowService;
    private final BarFollowMapper followMapper;
    private final UserMapper userMapper;
    private final BarAccessService access;

    @Transactional
    public CreateBarVo createBar(CreateBarDto createBarDto,Integer userid) {
        Bar bar=new Bar();
        bar.setBarName(createBarDto.getBarName());
        bar.setBarBio(createBarDto.getBarBio());
        bar.setCreateId(userid);
        int rows = barMapper.insert(bar);

        if(rows!=1){
            throw new BusinessException(ErrorCode.CREATE_BAR_FAILED);
        }
        barFollowService.followNewBar(bar.getBarId(), userid);
        CreateBarVo createBarVo=new CreateBarVo();
        BeanUtils.copyProperties(bar,createBarVo);

        createBarVo.setBarAvatar(BAR_DEFAULT_AVATAR);


        return createBarVo;
    }

    @Transactional(readOnly = true)
    public GetBarDetailVo getBarDetail(Integer barId, LoginUser viewer) {
        if (barId == null || barId <= 0) throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        Bar bar = barMapper.selectById(barId);
        if (!ContentVisibility.isBarVisible(bar)) throw new BusinessException(ErrorCode.BAR_NOT_FOUND);
        access.requireRead(barId, viewer);
        return assemble(List.of(bar), activeUserId(viewer)).getFirst();
    }

    @Transactional(readOnly = true)
    public IPage<GetBarDetailVo> discover(Integer page, String sort, LoginUser viewer) {
        validatePage(page);
        if (!"hot".equals(sort) && !"latest".equals(sort)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
        Page<Bar> request = new Page<>(page, PAGE_SIZE);
        var result = "hot".equals(sort) ? barMapper.hot(request, viewer == null ? null : viewer.userId())
                : barMapper.selectPage(request, BarAccessService.visibleBars(viewer).orderByDesc(Bar::getCreateTime, Bar::getBarId));
        return toPage(result, activeUserId(viewer));
    }

    @Transactional(readOnly = true)
    public IPage<GetBarDetailVo> following(Integer page, LoginUser viewer) {
        Integer userId = requireViewer(page, viewer);
        if (userId == null) return new Page<>(page, PAGE_SIZE);
        return toPage(barMapper.following(new Page<>(page, PAGE_SIZE), userId), userId);
    }

    @Transactional(readOnly = true)
    public IPage<GetBarDetailVo> created(Integer page, LoginUser viewer) {
        Integer userId = requireViewer(page, viewer);
        if (userId == null) return new Page<>(page, PAGE_SIZE);
        var query = visibleBarsNewestFirst().eq(Bar::getCreateId, userId);
        return toPage(barMapper.selectPage(new Page<>(page, PAGE_SIZE), query), userId);
    }

    @Transactional(readOnly = true)
    public BarCountsVo counts(int userId) {
        long created = barMapper.selectCount(visibleBars().eq(Bar::getCreateId, userId));
        return new BarCountsVo(barMapper.followedBarCount(userId), created);
    }

    private LambdaQueryWrapper<Bar> visibleBars() {
        return new LambdaQueryWrapper<Bar>().eq(Bar::getStatus, 1);
    }

    private LambdaQueryWrapper<Bar> visibleBarsNewestFirst() {
        return visibleBars().orderByDesc(Bar::getCreateTime, Bar::getBarId);
    }

    private void validatePage(Integer page) {
        if (page == null || page <= 0) throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }

    private Integer activeUserId(LoginUser viewer) {
        if (viewer == null || viewer.userId() == null) return null;
        User user = userMapper.selectOne(new LambdaQueryWrapper<User>()
                .select(User::getStatus).eq(User::getUserId, viewer.userId()));
        return user != null && Integer.valueOf(1).equals(user.getStatus()) ? viewer.userId() : null;
    }

    private Integer requireViewer(Integer page, LoginUser viewer) {
        if (viewer == null || viewer.userId() == null) throw new BusinessException(ErrorCode.AUTH_REQUIRED);
        validatePage(page);
        if (viewer.userId() <= 0) throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        return activeUserId(viewer);
    }

    private IPage<GetBarDetailVo> toPage(IPage<Bar> page, Integer userId) {
        var result = new Page<GetBarDetailVo>(page.getCurrent(), page.getSize(), page.getTotal());
        return result.setRecords(assemble(page.getRecords(), userId));
    }

    // 所有查询在遍历前按本页 ID 完成，详情与各列表共用同一套权限和计数规则。
    private List<GetBarDetailVo> assemble(List<Bar> bars, Integer userId) {
        if (bars.isEmpty()) return List.of();
        var ids = bars.stream().map(Bar::getBarId).toList();
        var followers = countMap(barMapper.followerCounts(ids));
        var posts = countMap(barMapper.postCounts(ids));
        Set<Integer> followed = userId == null ? Set.of() : followMapper.selectList(
                new LambdaQueryWrapper<BarFollow>().select(BarFollow::getBarId)
                        .eq(BarFollow::getUserId, userId).eq(BarFollow::getStatus, 1)
                        .in(BarFollow::getBarId, ids))
                .stream().map(BarFollow::getBarId).collect(Collectors.toSet());

        return bars.stream().map(bar -> {
            Integer id = bar.getBarId();
            boolean owner = userId != null && userId.equals(bar.getCreateId());
            var vo = new GetBarDetailVo();
            BeanUtils.copyProperties(bar, vo);
            if (vo.getBarAvatar() == null || vo.getBarAvatar().isBlank()) vo.setBarAvatar(BAR_DEFAULT_AVATAR);
            vo.setOwner(owner);
            vo.setCanFollow(userId != null && !owner);
            vo.setFollowed(followed.contains(id));
            vo.setFollowerCount(followers.getOrDefault(id, 0L));
            vo.setPostCount(posts.getOrDefault(id, 0L));
            return vo;
        }).toList();
    }

    private Map<Integer, Long> countMap(List<BarMapper.BarCount> counts) {
        return counts.stream().collect(Collectors.toMap(BarMapper.BarCount::barId, BarMapper.BarCount::total));
    }
}
