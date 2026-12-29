package com.roamcattery.blog.post;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface SyncTaskMapper extends BaseMapper<SyncTaskRow> {

    @Select("SELECT * FROM sync_task ORDER BY started_at DESC, seq DESC LIMIT 1")
    SyncTaskRow selectLatest();

    @Select("SELECT * FROM sync_task ORDER BY started_at DESC, seq DESC LIMIT #{limit}")
    List<SyncTaskRow> selectRecent(@Param("limit") int limit);

    @Select("SELECT COUNT(*) FROM sync_task WHERE status = 'RUNNING'")
    int countRunning();

    @Select("SELECT started_at FROM sync_task WHERE trigger_type = 'SCHEDULED' "
            + "ORDER BY started_at DESC, seq DESC LIMIT 1")
    LocalDateTime selectLatestScheduledStartedAt();

    @Update("UPDATE sync_task SET status = 'FAILED', message = #{message}, finished_at = #{now} "
            + "WHERE status = 'RUNNING'")
    int failRunning(@Param("message") String message, @Param("now") LocalDateTime now);
}
