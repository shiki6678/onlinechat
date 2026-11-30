package org.example.onlinechat.bar.service;


import lombok.RequiredArgsConstructor;
import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.bar.pojo.dto.CreateBarDto;
import org.example.onlinechat.bar.pojo.entity.Bar;
import org.example.onlinechat.bar.pojo.vo.CreateBarVo;
import org.example.onlinechat.bar.pojo.vo.GetBarDetailVo;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.springframework.stereotype.Service;

import static org.example.onlinechat.config.DefaultAvatarUtils.BAR_DEFAULT_AVATAR;

@Service
@RequiredArgsConstructor
public class BarService {
    private final BarMapper barMapper;
    public CreateBarVo createBar(CreateBarDto createBarDto,Integer userid) {
        Bar bar=new Bar();
        bar.setBarName(createBarDto.getBarName());
        bar.setBarBio(createBarDto.getBarBio());
        bar.setCreateId(userid);
        int rows = barMapper.insert(bar);

        if(rows!=1){
            throw new IllegalStateException("创建吧失败");
        }
        CreateBarVo createBarVo=new CreateBarVo();
        createBarVo.setBarName(bar.getBarName());
        createBarVo.setBarAvatar(BAR_DEFAULT_AVATAR);
        createBarVo.setBarBio(bar.getBarBio());
        createBarVo.setBarId(bar.getBarId());
        return createBarVo;
    }

    public GetBarDetailVo getBarDetail(Integer barId) {

        Bar bar=barMapper.selectById(barId);
        if(bar==null){
            throw new BusinessException(ErrorCode.BAR_NOT_FOUND);
        }
        GetBarDetailVo getBarDetailVo=new GetBarDetailVo();
        getBarDetailVo.setBarAvatar(bar.getBarAvatar());
        getBarDetailVo.setBarName(bar.getBarName());
        getBarDetailVo.setBarBio(bar.getBarBio());
        return getBarDetailVo;
    }
}
