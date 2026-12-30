package com.geekyan.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.geekyan.domain.entity.GyReviewLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 自适应复习调度日志 Mapper
 */
@Mapper
public interface GyReviewLogMapper extends BaseMapper<GyReviewLog> {
}