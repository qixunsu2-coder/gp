package com.geekyan.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.geekyan.domain.entity.GyAiNote;
import org.apache.ibatis.annotations.Mapper;

/**
 * AI 记录本 Mapper
 */
@Mapper
public interface GyAiNoteMapper extends BaseMapper<GyAiNote> {
}