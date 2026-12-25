package org.example.onlinechat.admin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.example.onlinechat.admin.pojo.entity.ModerationLog;

@Mapper
public interface ModerationLogMapper extends BaseMapper<ModerationLog> {
}
