-- V3：补齐文档类型（章节讲解 / 考点总结），用于「AI 对练出题优先检索考点总结」
ALTER TABLE `gy_kb_document`
  ADD COLUMN `doc_type` varchar(16) NOT NULL DEFAULT 'CHAPTER_NOTE'
    COMMENT '文档类型(CHAPTER_NOTE章节讲解 / EXAM_SUMMARY考点总结)' AFTER `file_type`,
  ADD KEY `idx_user_doc_type` (`user_id`,`doc_type`);

-- 历史数据回填：VesselPaper 中 EX- 开头的文件均为考点总结
UPDATE `gy_kb_document` SET `doc_type` = 'EXAM_SUMMARY' WHERE `file_name` LIKE 'EX-%';