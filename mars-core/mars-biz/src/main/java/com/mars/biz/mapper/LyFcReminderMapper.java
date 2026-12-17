package com.mars.biz.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mars.biz.entity.LyFcReminder;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface LyFcReminderMapper extends BaseMapper<LyFcReminder> {

  @Select(
      "SELECT DISTINCT u.id FROM sys_user u"
          + " JOIN sys_user_role ur ON ur.user_id = u.id"
          + " JOIN sys_role r ON r.id = ur.role_id"
          + " WHERE r.code = #{roleCode} AND r.status = 1 AND r.deleted = 0"
          + " AND u.status = 1 AND u.deleted = 0 ORDER BY u.id")
  List<Long> findActiveUserIdsByRoleCode(@Param("roleCode") String roleCode);

  @Insert(
      "INSERT IGNORE INTO ly_fc_reminder(node_id, status, due_date, due_version, point, channel, remind_at, sent_at)"
          + " VALUES (#{nodeId}, #{status}, #{dueDate}, #{dueVersion}, #{point}, #{channel}, NOW(), NOW())")
  int insertIgnoreSent(
      @Param("nodeId") long nodeId,
      @Param("status") String status,
      @Param("dueDate") LocalDate dueDate,
      @Param("dueVersion") int dueVersion,
      @Param("point") int point,
      @Param("channel") String channel);
}
