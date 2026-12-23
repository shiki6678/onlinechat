package org.example.onlinechat.notification.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
import org.example.onlinechat.notification.pojo.entity.Notification;

@Mapper
public interface NotificationMapper
        extends BaseMapper<Notification> {
    @Insert("""
    INSERT INTO notifications(
        receiver_id, sender_id, type,
        post_id, comment_id, root_id, event_key
    )
    VALUES(
        #{receiverId}, #{senderId}, #{type},
        #{postId}, #{commentId}, #{rootId}, #{eventKey}
    )
    ON DUPLICATE KEY UPDATE
        notification_id = notification_id
    """)
    void insertIfAbsent(Notification notification);

    @Update("""
        UPDATE notifications SET is_read = 1, read_time = CURRENT_TIMESTAMP(3)
        WHERE receiver_id = #{receiverId} AND notification_id = #{id} AND is_read = 0
        """)
    int markRead(@Param("receiverId") int receiverId, @Param("id") long id);

    @Update("""
        UPDATE notifications SET is_read = 1, read_time = CURRENT_TIMESTAMP(3)
        WHERE receiver_id = #{receiverId} AND is_read = 0
        """)
    int markAllRead(@Param("receiverId") int receiverId);
}
