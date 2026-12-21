package org.example.onlinechat.user.service;

import lombok.RequiredArgsConstructor;
import org.example.onlinechat.bar.service.BarService;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.user.mapper.UserMapper;
import org.example.onlinechat.user.pojo.entity.User;
import org.example.onlinechat.user.pojo.vo.PrivateInfo;
import org.example.onlinechat.user.pojo.vo.UserDetailVo;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class UserService {
    private final UserMapper userMapper;
    private final FollowService followService;
    private final BarService barService;
    public UserDetailVo getUserDetail(LoginUser loginUser,Integer selectId) {
        Integer userId = loginUser == null ? null : loginUser.userId();
        if(selectId == null || selectId<=0){
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
        User user=userMapper.selectById(selectId);
        if (user == null || !Integer.valueOf(1).equals(user.getStatus())) {
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }
        UserDetailVo userDetailVo=new UserDetailVo();
        BeanUtils.copyProperties(user,userDetailVo);

        if(userId==null||!userId.equals(selectId)){
            userDetailVo.setCanEdit(false);
            userDetailVo.setPrivateInfo(null);
            return userDetailVo;
        }
        userDetailVo.setCanEdit(true);
        var counts = followService.counts(selectId);
        userDetailVo.setFollowingCount(counts.followingCount());
        userDetailVo.setFriendCount(counts.friendCount());
        userDetailVo.setFollowerCount(counts.followerCount());
        var barCounts = barService.counts(selectId);
        userDetailVo.setFollowedBarCount(barCounts.followedBarCount());
        userDetailVo.setCreatedBarCount(barCounts.createdBarCount());
        PrivateInfo privateInfo=new PrivateInfo();
        BeanUtils.copyProperties(user,privateInfo);
        userDetailVo.setPrivateInfo(privateInfo);
        return userDetailVo;
    }
}
