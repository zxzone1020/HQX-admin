package com.mars.biz.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mars.biz.entity.LyState;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface LyStateMapper extends BaseMapper<LyState> {

  @Select("SELECT id, batch_id, revision FROM ly_state WHERE id = 1 FOR UPDATE")
  LyState selectHeadForUpdate();

  @Update("UPDATE ly_state SET batch_id = #{batchId}, revision = revision + 1 WHERE id = 1")
  int activateBatch(@Param("batchId") Long batchId);

  @Update("UPDATE ly_state SET revision = revision + 1 WHERE id = 1")
  int bumpRevision();
}
