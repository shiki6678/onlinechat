package org.example.onlinechat.bar.service;


import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.bar.pojo.vo.BarCountsVo;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.bar.pojo.dto.CreateBarDto;
import org.example.onlinechat.bar.pojo.entity.Bar;
import org.example.onlinechat.bar.pojo.vo.CreateBarVo;
import org.example.onlinechat.bar.pojo.vo.GetBarDetailVo;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;

import static org.example.onlinechat.config.DefaultAvatarUtils.BAR_DEFAULT_AVATAR;

@Service
@RequiredArgsConstructor
public class BarService {
    private final BarMapper barMapper;
    private final BarFollowService barFollowService;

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
        var detail = barMapper.detail(barId, viewer == null ? null : viewer.userId());
        if (detail == null) throw new BusinessException(ErrorCode.BAR_NOT_FOUND);
        fillBarInfo(List.of(detail));
        return detail;
    }

    @Transactional(readOnly = true)
    public IPage<GetBarDetailVo> following(Integer page, LoginUser viewer) {
        int userId = requireViewer(page, viewer);
        var result = barMapper.following(new Page<>(page, 20), userId);
        fillBarInfo(result.getRecords());
        return result;
    }

    @Transactional(readOnly = true)
    public IPage<GetBarDetailVo> created(Integer page, LoginUser viewer) {
        int userId = requireViewer(page, viewer);
        var result = barMapper.created(new Page<>(page, 20), userId);
        fillBarInfo(result.getRecords());
        return result;
    }

    @Transactional(readOnly = true)
    public BarCountsVo counts(int userId) {
        return new BarCountsVo(barMapper.followedBarCount(userId), barMapper.createdBarCount(userId));
    }

    private int requireViewer(Integer page, LoginUser viewer) {
        if (viewer == null || viewer.userId() == null) throw new BusinessException(ErrorCode.AUTH_REQUIRED);
        if (page == null || page <= 0 || viewer.userId() <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
        return viewer.userId();
    }

    private void fillBarInfo(List<GetBarDetailVo> bars) {
        if (bars.isEmpty()) return;
        // Redis 集合可能仅恢复了部分关系，按当前页批量统计有效关注人数。
        var counts = new HashMap<Integer, Long>();
        var ids = bars.stream().map(GetBarDetailVo::getBarId).toList();
        barMapper.followerCounts(ids).forEach(row -> counts.put(row.barId(), row.total()));
        for (var bar : bars) {
            bar.setFollowerCount(counts.getOrDefault(bar.getBarId(), 0L));
            if (bar.getBarAvatar() == null || bar.getBarAvatar().isBlank()) bar.setBarAvatar(BAR_DEFAULT_AVATAR);
        }
    }
}
