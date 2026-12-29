package com.roamcattery.blog.post;

import java.util.Collection;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface PostTagMapper {

    @Insert("INSERT IGNORE INTO post_tag (post_id, tag_id) VALUES (#{postId}, #{tagId})")
    int insertIgnore(@Param("postId") long postId, @Param("tagId") long tagId);

    @Delete("DELETE FROM post_tag WHERE post_id = #{postId}")
    int deleteByPostId(@Param("postId") long postId);

    @Delete("DELETE FROM post_tag WHERE tag_id = #{tagId}")
    int deleteByTagId(@Param("tagId") long tagId);

    @Delete("<script>DELETE FROM post_tag WHERE post_id IN "
            + "<foreach item='id' collection='postIds' open='(' separator=',' close=')'>#{id}</foreach> "
            + "AND tag_id IN "
            + "<foreach item='id' collection='tagIds' open='(' separator=',' close=')'>#{id}</foreach>"
            + "</script>")
    int deleteBatch(@Param("postIds") Collection<Long> postIds, @Param("tagIds") Collection<Long> tagIds);

    @Select("<script>SELECT pt.post_id AS post_id, t.id AS tag_id, t.name AS tag_name "
            + "FROM post_tag pt JOIN tag t ON t.id = pt.tag_id WHERE pt.post_id IN "
            + "<foreach item='id' collection='postIds' open='(' separator=',' close=')'>#{id}</foreach> "
            + "ORDER BY t.name</script>")
    List<PostTagRow> selectRowsByPostIds(@Param("postIds") Collection<Long> postIds);
}
