package com.roamcattery.blog.post;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface PostMapper extends BaseMapper<Post> {

    @Update("UPDATE post SET dir_path = #{dirPath} WHERE id = #{id}")
    int updateDirPath(@Param("id") long id, @Param("dirPath") String dirPath);

    @Select("SELECT COUNT(*) FROM post WHERE dir_path = #{dirPath} OR LEFT(dir_path, CHAR_LENGTH(#{prefix})) = #{prefix}")
    long countByDirPrefix(@Param("dirPath") String dirPath, @Param("prefix") String prefix);

    @Select("SELECT COUNT(*) FROM post WHERE deleted_at IS NULL "
            + "AND (dir_path = #{dirPath} OR LEFT(dir_path, CHAR_LENGTH(#{prefix})) = #{prefix})")
    long countByDirPrefixExcludingDeleted(@Param("dirPath") String dirPath, @Param("prefix") String prefix);

    @Select("SELECT dir_path AS dir_path, COUNT(*) AS post_count FROM post "
            + "WHERE deleted_at IS NULL GROUP BY dir_path")
    List<DirCountRow> selectDirCounts();

    @Select("SELECT DISTINCT dir_path FROM post WHERE dir_path IS NOT NULL AND dir_path <> ''")
    List<String> selectDistinctNonEmptyDirs();

    @Update("UPDATE post SET published_at = scheduled_at, draft = 0, scheduled_at = NULL "
            + "WHERE draft = 1 AND scheduled_at IS NOT NULL AND scheduled_at <= #{now} AND deleted_at IS NULL")
    int publishDue(@Param("now") java.time.LocalDateTime now);

    @Update("UPDATE post SET deleted_at = #{now} WHERE id = #{id} AND deleted_at IS NULL")
    int softDelete(@Param("id") long id, @Param("now") java.time.LocalDateTime now);

    @Update("UPDATE post SET deleted_at = NULL, draft = #{draft}, scheduled_at = #{scheduledAt} "
            + "WHERE id = #{id} AND deleted_at IS NOT NULL")
    int restore(@Param("id") long id, @Param("draft") boolean draft,
                @Param("scheduledAt") java.time.LocalDateTime scheduledAt);
}
