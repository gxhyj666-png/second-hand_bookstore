package com.textbook.loop.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.textbook.loop.domain.SysCourseTextbook;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface SysCourseTextbookMapper extends BaseMapper<SysCourseTextbook> {

    /** 物理删除绑定行：表上 uk(course_id, textbook_id) 不含 deleted，软删会挡住重新绑定同一对课程与教材。 */
    @Delete("delete from sys_course_textbook where id = #{id}")
    int hardDeleteById(@Param("id") Long id);

    @Delete("delete from sys_course_textbook where textbook_id = #{textbookId}")
    int hardDeleteByTextbookId(@Param("textbookId") Long textbookId);
}
