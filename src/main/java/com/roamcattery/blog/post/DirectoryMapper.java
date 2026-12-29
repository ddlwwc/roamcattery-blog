package com.roamcattery.blog.post;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface DirectoryMapper extends BaseMapper<Directory> {

    @Insert("INSERT IGNORE INTO directory (path) VALUES (#{path})")
    int insertIgnore(@Param("path") String path);

    @Select("SELECT id, path, created_at FROM directory ORDER BY path")
    List<Directory> listAll();

    @Select("SELECT COUNT(*) FROM directory WHERE path = #{path}")
    long countByPath(@Param("path") String path);

    @Update("UPDATE directory SET path = CONCAT(#{newPath}, SUBSTRING(path, CHAR_LENGTH(#{oldPath}) + 1)) "
            + "WHERE path = #{oldPath} OR LEFT(path, CHAR_LENGTH(#{oldPrefix})) = #{oldPrefix}")
    int renameDirectoryPrefix(@Param("oldPath") String oldPath,
                              @Param("oldPrefix") String oldPrefix,
                              @Param("newPath") String newPath);

    @Update("UPDATE post SET dir_path = CONCAT(#{newPath}, SUBSTRING(dir_path, CHAR_LENGTH(#{oldPath}) + 1)) "
            + "WHERE dir_path = #{oldPath} OR LEFT(dir_path, CHAR_LENGTH(#{oldPrefix})) = #{oldPrefix}")
    int renamePostPrefix(@Param("oldPath") String oldPath,
                         @Param("oldPrefix") String oldPrefix,
                         @Param("newPath") String newPath);

    @Delete("DELETE FROM directory WHERE path = #{path}")
    int deleteByPath(@Param("path") String path);
}
