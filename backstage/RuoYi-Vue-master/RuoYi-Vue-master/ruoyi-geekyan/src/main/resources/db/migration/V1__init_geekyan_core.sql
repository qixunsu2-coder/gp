CREATE TABLE IF NOT EXISTS `gy_subject` (
  `subject_id` bigint NOT NULL AUTO_INCREMENT COMMENT '科目ID',
  `subject_code` varchar(32) NOT NULL COMMENT '科目编码(DS/CO/OS/CN)',
  `subject_name` varchar(64) NOT NULL COMMENT '科目名称',
  `system_prompt` text NOT NULL COMMENT '该学科专属系统提示词',
  `sort_order` int NOT NULL DEFAULT '0' COMMENT '排序号',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`subject_id`),
  UNIQUE KEY `uk_subject_code` (`subject_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='考研科目与学科提示词表';

CREATE TABLE IF NOT EXISTS `gy_chapter` (
  `chapter_id` bigint NOT NULL AUTO_INCREMENT COMMENT '章节ID',
  `subject_id` bigint NOT NULL COMMENT '所属科目ID',
  `chapter_name` varchar(128) NOT NULL COMMENT '章节名称',
  `sort_order` int NOT NULL DEFAULT '0' COMMENT '排序号',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`chapter_id`),
  KEY `idx_subject_sort` (`subject_id`,`sort_order`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='学科章节表';

CREATE TABLE IF NOT EXISTS `gy_knowledge_point` (
  `kp_id` bigint NOT NULL AUTO_INCREMENT COMMENT '知识点ID',
  `subject_id` bigint NOT NULL COMMENT '所属科目ID',
  `chapter_id` bigint NOT NULL COMMENT '所属章节ID',
  `kp_name` varchar(128) NOT NULL COMMENT '知识点名称',
  `base_difficulty` tinyint NOT NULL DEFAULT '3' COMMENT '基础难度系数(1简单~5困难)',
  `description` varchar(500) DEFAULT NULL COMMENT '考点简要说明',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`kp_id`),
  KEY `idx_subject_chapter` (`subject_id`,`chapter_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='核心知识点表';

CREATE TABLE IF NOT EXISTS `gy_kb_document` (
  `doc_id` bigint NOT NULL AUTO_INCREMENT COMMENT '文档ID',
  `user_id` bigint NOT NULL COMMENT '所属用户ID',
  `scope_type` tinyint(1) NOT NULL DEFAULT '1' COMMENT '作用域(1个人资料 2示范公共资料)',
  `subject_id` bigint NOT NULL COMMENT '所属科目ID',
  `chapter_id` bigint DEFAULT NULL COMMENT '所属章节ID(可选)',
  `file_name` varchar(255) NOT NULL COMMENT '原始文件名',
  `relative_path` varchar(255) DEFAULT NULL COMMENT 'Zip批量导入时的相对路径',
  `file_type` varchar(16) NOT NULL DEFAULT 'MD' COMMENT '文件类型(MD/TXT/AI_NOTE)',
  `source_type` tinyint(1) NOT NULL DEFAULT '1' COMMENT '来源(1用户上传 2AI笔记回流)',
  `source_note_id` bigint DEFAULT NULL COMMENT '若为笔记回流，关联 gy_ai_note.note_id',
  `file_path` varchar(500) DEFAULT NULL COMMENT '服务器本地存储路径',
  `asset_dir` varchar(255) DEFAULT NULL COMMENT '配套静态图片目录(/profile/kb_assets/{docId}/)',
  `raw_content` longtext COMMENT '清洗后的纯文本正文',
  `content_hash` varchar(64) NOT NULL COMMENT '清洗后正文的SHA-256指纹(防重复导入)',
  `chunk_size` int NOT NULL DEFAULT '500' COMMENT '切块长度参数(用于论文对比实验)',
  `chunk_overlap` int NOT NULL DEFAULT '50' COMMENT '切块重叠长度',
  `chunk_count` int NOT NULL DEFAULT '0' COMMENT '生成切片总数',
  `embed_status` tinyint(1) NOT NULL DEFAULT '0' COMMENT '向量化状态(0待处理 1处理中 2已完成 3失败)',
  `error_msg` varchar(500) DEFAULT NULL COMMENT '失败原因说明',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`doc_id`),
  UNIQUE KEY `uk_user_hash` (`user_id`,`content_hash`),
  KEY `idx_user_subject` (`user_id`,`subject_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='个人学习资料文档表';

CREATE TABLE IF NOT EXISTS `gy_kb_chunk` (
  `chunk_id` bigint NOT NULL AUTO_INCREMENT COMMENT '知识块ID',
  `doc_id` bigint NOT NULL COMMENT '所属文档ID',
  `user_id` bigint NOT NULL COMMENT '所属用户ID(冗余便于隔离校验)',
  `subject_id` bigint NOT NULL COMMENT '所属科目ID',
  `chapter_id` bigint DEFAULT NULL COMMENT '所属章节ID',
  `chunk_index` int NOT NULL DEFAULT '0' COMMENT '在文档中的顺序下标',
  `heading_path` varchar(255) DEFAULT NULL COMMENT 'Markdown标题面包屑(如 操作系统 > 内存管理 > 页表)',
  `content` text NOT NULL COMMENT '切片文本内容',
  `char_length` int NOT NULL DEFAULT '0' COMMENT '字符长度',
  `vector_id` varchar(64) DEFAULT NULL COMMENT 'Qdrant向量库Point UUID',
  `meta_json` json DEFAULT NULL COMMENT '扩展元数据(来源文件、自定义标签等)',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`chunk_id`),
  KEY `idx_doc_id` (`doc_id`),
  KEY `idx_user_subject` (`user_id`,`subject_id`),
  KEY `idx_vector_id` (`vector_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='知识文档切片表';

CREATE TABLE IF NOT EXISTS `gy_ai_session` (
  `session_id` bigint NOT NULL AUTO_INCREMENT COMMENT '会话ID',
  `user_id` bigint NOT NULL COMMENT '所属用户ID',
  `subject_id` bigint NOT NULL COMMENT '所属科目ID',
  `kp_id` bigint DEFAULT NULL COMMENT '指定知识点ID(对练模式使用)',
  `session_type` tinyint(1) NOT NULL DEFAULT '1' COMMENT '会话类型(1多学科辅导 2AI对练)',
  `title` varchar(128) NOT NULL DEFAULT '新对话' COMMENT '会话标题',
  `use_rag` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否开启个人资料库RAG(0否 1是)',
  `status` tinyint(1) NOT NULL DEFAULT '1' COMMENT '状态(1进行中 2已结束)',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`session_id`),
  KEY `idx_user_type_update` (`user_id`,`session_type`,`update_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI辅导与对练会话表';

CREATE TABLE IF NOT EXISTS `gy_ai_message` (
  `msg_id` bigint NOT NULL AUTO_INCREMENT COMMENT '消息ID',
  `session_id` bigint NOT NULL COMMENT '所属会话ID',
  `user_id` bigint NOT NULL COMMENT '所属用户ID',
  `role` varchar(16) NOT NULL COMMENT '角色(user/assistant/tool)',
  `content` longtext NOT NULL COMMENT '消息正文',
  `retrieved_chunks_json` json DEFAULT NULL COMMENT 'RAG命中的chunk列表及相似度分数(前端溯源与论文评估)',
  `tool_calls_json` json DEFAULT NULL COMMENT '本次触发的@Tool调用记录',
  `token_usage` int DEFAULT NULL COMMENT '本次消耗Token估算',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`msg_id`),
  KEY `idx_session_time` (`session_id`,`create_time`),
  KEY `idx_user_id` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI对话消息记录表';

CREATE TABLE IF NOT EXISTS `gy_ai_note` (
  `note_id` bigint NOT NULL AUTO_INCREMENT COMMENT '笔记ID',
  `user_id` bigint NOT NULL COMMENT '所属用户ID',
  `subject_id` bigint NOT NULL COMMENT '所属科目ID',
  `chapter_id` bigint DEFAULT NULL COMMENT '所属章节ID',
  `kp_id` bigint DEFAULT NULL COMMENT '关联知识点ID',
  `source_type` tinyint(1) NOT NULL DEFAULT '1' COMMENT '来源(1AI辅导 2AI对练)',
  `source_id` bigint DEFAULT NULL COMMENT '来源ID(session_id 或 record_id)',
  `title` varchar(128) NOT NULL COMMENT '笔记标题',
  `content` longtext NOT NULL COMMENT '笔记正文',
  `difficulty` tinyint NOT NULL DEFAULT '3' COMMENT '知识点难度(1~5)',
  `error_type` varchar(64) DEFAULT NULL COMMENT '易错类型标签',
  `content_hash` varchar(64) NOT NULL COMMENT '内容指纹(用于简单去重)',
  `in_review_pool` tinyint(1) NOT NULL DEFAULT '1' COMMENT '是否已纳入复习池(0否 1是)',
  `is_synced_to_kb` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否已回流至个人资料库(0否 1是)',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`note_id`),
  UNIQUE KEY `uk_user_note_hash` (`user_id`,`content_hash`),
  KEY `idx_user_subject_kp` (`user_id`,`subject_id`,`kp_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI记录本表';

CREATE TABLE IF NOT EXISTS `gy_practice_record` (
  `record_id` bigint NOT NULL AUTO_INCREMENT COMMENT '对练作答记录ID',
  `user_id` bigint NOT NULL COMMENT '所属用户ID',
  `session_id` bigint DEFAULT NULL COMMENT '关联对练会话ID',
  `subject_id` bigint NOT NULL COMMENT '所属科目ID',
  `chapter_id` bigint DEFAULT NULL COMMENT '所属章节ID',
  `kp_id` bigint NOT NULL COMMENT '关联知识点ID',
  `question_content` text NOT NULL COMMENT '题干内容',
  `standard_answer` text NOT NULL COMMENT '参考答案与解析',
  `user_answer` text COMMENT '用户作答内容',
  `is_correct` tinyint(1) NOT NULL COMMENT '是否答对(0错 1对)',
  `cost_seconds` int NOT NULL DEFAULT '0' COMMENT '作答耗时(秒)',
  `error_type` varchar(64) DEFAULT NULL COMMENT '易错类型(概念混淆/边界遗漏/计算失误等)',
  `difficulty` tinyint NOT NULL DEFAULT '3' COMMENT '题目难度(1~5)',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '作答时间',
  PRIMARY KEY (`record_id`),
  KEY `idx_user_kp_time` (`user_id`,`kp_id`,`create_time`),
  KEY `idx_user_subject_time` (`user_id`,`subject_id`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI对练作答流水表';

CREATE TABLE IF NOT EXISTS `gy_review_item` (
  `item_id` bigint NOT NULL AUTO_INCREMENT COMMENT '复习项ID',
  `user_id` bigint NOT NULL COMMENT '所属用户ID',
  `item_type` tinyint(1) NOT NULL DEFAULT '1' COMMENT '复习项类型(1知识点 2AI笔记 3对练错题)',
  `ref_id` bigint NOT NULL COMMENT '关联实体ID(kp_id / note_id / record_id)',
  `subject_id` bigint NOT NULL COMMENT '所属科目ID',
  `chapter_id` bigint DEFAULT NULL COMMENT '所属章节ID',
  `kp_id` bigint NOT NULL COMMENT '关联知识点ID',
  `difficulty` tinyint NOT NULL DEFAULT '3' COMMENT '难度系数(1~5)',
  `total_attempts` int NOT NULL DEFAULT '0' COMMENT '累计作答/复习次数',
  `correct_count` int NOT NULL DEFAULT '0' COMMENT '累计正确次数',
  `error_count` int NOT NULL DEFAULT '0' COMMENT '累计错误次数',
  `consecutive_errors` int NOT NULL DEFAULT '0' COMMENT '当前连续错误次数',
  `recent_results` varchar(32) NOT NULL DEFAULT '' COMMENT '最近5次结果序列(如 1,0,1,1,1)',
  `mastery_score` decimal(5,2) NOT NULL DEFAULT '0.00' COMMENT '当前掌握度(0.00~100.00)',
  `current_interval_days` int NOT NULL DEFAULT '1' COMMENT '当前调度间隔(天)',
  `review_priority` decimal(6,4) NOT NULL DEFAULT '0.5000' COMMENT '复习优先级分值(越大越优先)',
  `last_review_time` datetime DEFAULT NULL COMMENT '上次复习时间',
  `next_review_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '下一次计划复习时间',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`item_id`),
  UNIQUE KEY `uk_user_item` (`user_id`,`item_type`,`ref_id`),
  KEY `idx_user_next_review` (`user_id`,`next_review_time`,`review_priority`),
  KEY `idx_user_subject_kp` (`user_id`,`subject_id`,`kp_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='复习池与用户知识点状态表';

CREATE TABLE IF NOT EXISTS `gy_review_log` (
  `log_id` bigint NOT NULL AUTO_INCREMENT COMMENT '调度日志ID',
  `item_id` bigint NOT NULL COMMENT '关联复习项ID',
  `user_id` bigint NOT NULL COMMENT '所属用户ID',
  `kp_id` bigint NOT NULL COMMENT '关联知识点ID',
  `review_result` tinyint(1) NOT NULL COMMENT '复习表现(0未掌握/答错 1模糊 2掌握/答对)',
  `cost_seconds` int NOT NULL DEFAULT '0' COMMENT '本次复习耗时(秒)',
  `old_interval_days` int NOT NULL COMMENT '调整前间隔(天)',
  `new_interval_days` int NOT NULL COMMENT '调整后间隔(天)',
  `old_priority` decimal(6,4) NOT NULL COMMENT '调整前优先级',
  `new_priority` decimal(6,4) NOT NULL COMMENT '调整后优先级',
  `adjust_reason` varchar(255) DEFAULT NULL COMMENT '调度调整原因说明(论文实验分析依据)',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '复习完成时间',
  PRIMARY KEY (`log_id`),
  KEY `idx_item_time` (`item_id`,`create_time`),
  KEY `idx_user_time` (`user_id`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='自适应复习调度变化日志表';

CREATE TABLE IF NOT EXISTS `gy_daily_study_stat` (
  `stat_id` bigint NOT NULL AUTO_INCREMENT COMMENT '统计ID',
  `user_id` bigint NOT NULL COMMENT '所属用户ID',
  `study_date` date NOT NULL COMMENT '学习日期(YYYY-MM-DD)',
  `practice_count` int NOT NULL DEFAULT '0' COMMENT '当日对练总数',
  `practice_correct_count` int NOT NULL DEFAULT '0' COMMENT '当日对练正确数',
  `review_due_count` int NOT NULL DEFAULT '0' COMMENT '当日应复习数',
  `review_done_count` int NOT NULL DEFAULT '0' COMMENT '当日已完成复习数',
  `study_minutes` int NOT NULL DEFAULT '0' COMMENT '当日累计学习时长(分钟)',
  `active_hour_json` json DEFAULT NULL COMMENT '24小时活跃分布JSON(如 {"09":12,"21":35})',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`stat_id`),
  UNIQUE KEY `uk_user_date` (`user_id`,`study_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户每日学习行为统计表';

CREATE TABLE IF NOT EXISTS `gy_user_profile` (
  `user_id` bigint NOT NULL COMMENT '用户ID(关联 sys_user.user_id)',
  `target_school` varchar(128) DEFAULT NULL COMMENT '目标院校',
  `exam_year` int DEFAULT '2027' COMMENT '目标考研年份',
  `daily_question_goal` int NOT NULL DEFAULT '15' COMMENT '每日目标对练题数',
  `daily_review_goal` int NOT NULL DEFAULT '10' COMMENT '每日目标复习条目数',
  `remind_enabled` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否开启学习提醒(0否 1是)',
  `remind_time` varchar(16) DEFAULT '20:00' COMMENT '每日提醒时间(HH:mm)',
  `current_streak_days` int NOT NULL DEFAULT '0' COMMENT '当前连续学习天数',
  `max_streak_days` int NOT NULL DEFAULT '0' COMMENT '历史最长连续学习天数',
  `last_study_date` date DEFAULT NULL COMMENT '最近一次有效学习日期',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户考研目标与个性化配置表';

CREATE TABLE IF NOT EXISTS `gy_user_feedback` (
  `feedback_id` bigint NOT NULL AUTO_INCREMENT COMMENT '反馈ID',
  `user_id` bigint NOT NULL COMMENT '提交用户ID',
  `feedback_type` varchar(32) NOT NULL DEFAULT 'SUGGESTION' COMMENT '类型(BUG/SUGGESTION/AI_ERROR)',
  `content` text NOT NULL COMMENT '反馈内容',
  `related_msg_id` bigint DEFAULT NULL COMMENT '关联的AI消息ID(若为回答纠错)',
  `status` tinyint(1) NOT NULL DEFAULT '0' COMMENT '处理状态(0待处理 1已处理)',
  `admin_reply` varchar(500) DEFAULT NULL COMMENT '管理员回复',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '提交时间',
  PRIMARY KEY (`feedback_id`),
  KEY `idx_user_status` (`user_id`,`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户反馈表';