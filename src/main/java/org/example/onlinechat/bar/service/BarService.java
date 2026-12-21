package org.example.onlinechat.bar.service;


import lombok.RequiredArgsConstructor;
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

    public GetBarDetailVo getBarDetail(Integer barId) {

        Bar bar=barMapper.selectById(barId);
        if(bar==null){
            throw new BusinessException(ErrorCode.BAR_NOT_FOUND);
        }
        GetBarDetailVo getBarDetailVo=new GetBarDetailVo();
        BeanUtils.copyProperties(bar,getBarDetailVo);
        return getBarDetailVo;
    }
}
