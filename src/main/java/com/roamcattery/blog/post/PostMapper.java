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

    @Select("SELECT dir_path AS dir_path, COUNT(*) AS post_count FROM post "
            + "WHERE draft = 0 AND deleted_at IS NULL AND dir_path <> '' GROUP BY dir_path")
    List<DirCountRow> selectPublishedDirCounts();

    @Select("SELECT MD5(CONCAT_WS('|', COUNT(*), COALESCE(MAX(id), 0), "
            + "COALESCE(SUM(CRC32(CONCAT_WS(':', id, COALESCE(title, ''), COALESCE(summary, ''), "
            + "COALESCE(content_text, ''), COALESCE(dir_path, ''), COALESCE(kind, ''), "
            + "COALESCE(published_at, ''), COALESCE(updated_at, '')))), 0))) "
            + "FROM post WHERE draft = 0 AND deleted_at IS NULL")
    String selectPublishedSignature();

    @Select("SELECT DISTINCT dir_path FROM post WHERE dir_path IS NOT NULL AND dir_path <> ''")
    List<String> selectDistinctNonEmptyDirs();

    @Select("SELECT COUNT(*) AS all_count, "
            + "COALESCE(SUM(CASE WHEN draft = 0 THEN 1 ELSE 0 END), 0) AS published_count, "
            + "COALESCE(SUM(CASE WHEN draft = 1 AND scheduled_at IS NULL THEN 1 ELSE 0 END), 0) AS draft_count, "
            + "COALESCE(SUM(CASE WHEN draft = 1 AND scheduled_at IS NOT NULL THEN 1 ELSE 0 END), 0) AS scheduled_count "
            + "FROM post WHERE deleted_at IS NULL")
    java.util.Map<String, Object> selectAdminStatusCounts();

    @Select("<script>"
            + "SELECT p.id, p.title, p.summary, p.kind, p.dir_path, p.published_at "
            + "FROM post p WHERE p.draft = 0 AND p.deleted_at IS NULL AND p.id &lt;&gt; #{currentId} "
            + "AND ( "
            + "  (#{dir} &lt;&gt; '' AND p.dir_path = #{dir}) "
            + "  <if test=\"tagIds != null and !tagIds.isEmpty()\"> "
            + "  OR EXISTS (SELECT 1 FROM post_tag pt WHERE pt.post_id = p.id AND pt.tag_id IN "
            + "  <foreach collection=\"tagIds\" item=\"tid\" open=\"(\" separator=\",\" close=\")\">#{tid}</foreach>) "
            + "  </if> "
            + ") "
            + "</script>")
    List<Post> selectRelatedCandidates(@Param("currentId") long currentId,
                                       @Param("dir") String dir,
                                       @Param("tagIds") List<Long> tagIds);

    @Update("UPDATE post SET published_at = scheduled_at, draft = 0, scheduled_at = NULL "
            + "WHERE draft = 1 AND scheduled_at IS NOT NULL AND scheduled_at <= #{now} AND deleted_at IS NULL")
    int publishDue(@Param("now") java.time.LocalDateTime now);

    @Update("UPDATE post SET "
            + "published_at = CASE WHEN published_at IS NULL OR published_at > #{now} THEN #{now} ELSE published_at END, "
            + "draft = 0, scheduled_at = NULL "
            + "WHERE id = #{id} AND deleted_at IS NULL")
    int batchPublish(@Param("id") long id, @Param("now") java.time.LocalDateTime now);

    @Update("UPDATE post SET draft = 1, scheduled_at = NULL WHERE id = #{id} AND deleted_at IS NULL")
    int batchDraft(@Param("id") long id);

    @Update("UPDATE post SET deleted_at = #{now} WHERE id = #{id} AND deleted_at IS NULL")
    int softDelete(@Param("id") long id, @Param("now") java.time.LocalDateTime now);

    @Update("UPDATE post SET deleted_at = NULL, draft = #{draft}, scheduled_at = #{scheduledAt} "
            + "WHERE id = #{id} AND deleted_at IS NOT NULL")
    int restore(@Param("id") long id, @Param("draft") boolean draft,
                @Param("scheduledAt") java.time.LocalDateTime scheduledAt);
}
