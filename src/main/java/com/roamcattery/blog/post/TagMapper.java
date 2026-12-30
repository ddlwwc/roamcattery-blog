package com.roamcattery.blog.post;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface TagMapper extends BaseMapper<Tag> {

    @Select("SELECT t.id AS id, t.name AS name, COUNT(p.id) AS post_count "
            + "FROM tag t JOIN post_tag pt ON pt.tag_id = t.id "
            + "JOIN post p ON p.id = pt.post_id AND p.draft = 0 AND p.deleted_at IS NULL "
            + "GROUP BY t.id, t.name ORDER BY t.name")
    List<TagCountRow> selectPublishedCounts();

    @Select("SELECT t.id AS id, t.name AS name, COUNT(p.id) AS post_count "
            + "FROM tag t LEFT JOIN post_tag pt ON pt.tag_id = t.id "
            + "LEFT JOIN post p ON p.id = pt.post_id AND p.deleted_at IS NULL "
            + "GROUP BY t.id, t.name ORDER BY t.name")
    List<TagCountRow> selectAllCounts();

    @Select("SELECT MD5(CONCAT(COUNT(*), ':', "
            + "COALESCE(SUM(CRC32(CONCAT(t.id, ':', t.name, ':', x.cnt))), 0))) "
            + "FROM (SELECT pt.tag_id, COUNT(*) AS cnt FROM post_tag pt "
            + "JOIN post p ON p.id = pt.post_id AND p.draft = 0 AND p.deleted_at IS NULL "
            + "GROUP BY pt.tag_id) x JOIN tag t ON t.id = x.tag_id")
    String selectPublishedSignature();
}
