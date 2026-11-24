-- =============================================
-- 极研AI后台管理菜单SQL
-- 在若依 sys_menu 表中插入 geekyan 管理模块菜单
-- 执行前提：已执行 ry_20250417.sql 初始化若依基础表
-- =============================================

-- 一级菜单：极研管理
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2000, '极研管理', 0, 5, 'geekyan', NULL, NULL, 'Geekyan', 1, 0, 'M', '0', '0', '', 'education', 'admin', sysdate(), '', NULL, '极研AI管理目录');

-- 二级菜单：生词本管理
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2001, '生词本管理', 2000, 1, 'wordbook', 'geekyan/wordbook/index', NULL, 'WordBook', 1, 0, 'C', '0', '0', 'geekyan:wordbook:list', 'edit', 'admin', sysdate(), '', NULL, '生词本管理菜单');

-- 二级菜单：长难句管理
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2002, '长难句管理', 2000, 2, 'longsentence', 'geekyan/longsentence/index', NULL, 'LongSentence', 1, 0, 'C', '0', '0', 'geekyan:longsentence:list', 'documentation', 'admin', sysdate(), '', NULL, '长难句管理菜单');

-- 二级菜单：AI记录本管理
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2003, 'AI记录本', 2000, 3, 'ainote', 'geekyan/ainote/index', NULL, 'AiNote', 1, 0, 'C', '0', '0', 'geekyan:ainote:list', 'note', 'admin', sysdate(), '', NULL, 'AI记录本管理菜单');

-- 二级菜单：会话记录管理
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2004, '会话记录', 2000, 4, 'chatsession', 'geekyan/chatsession/index', NULL, 'ChatSession', 1, 0, 'C', '0', '0', 'geekyan:chatsession:list', 'message', 'admin', sysdate(), '', NULL, '会话记录管理菜单');

-- 二级菜单：聊天消息管理
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2005, '聊天消息', 2000, 5, 'chatmessage', 'geekyan/chatmessage/index', NULL, 'ChatMessage', 1, 0, 'C', '0', '0', 'geekyan:chatmessage:list', 'chat', 'admin', sysdate(), '', NULL, '聊天消息管理菜单');

-- 二级菜单：复习任务管理
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2006, '复习任务', 2000, 6, 'reviewtask', 'geekyan/reviewtask/index', NULL, 'ReviewTask', 1, 0, 'C', '0', '0', 'geekyan:reviewtask:list', 'time-range', 'admin', sysdate(), '', NULL, '复习任务管理菜单');

-- 二级菜单：学习记录管理
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2007, '学习记录', 2000, 7, 'learningrecord', 'geekyan/learningrecord/index', NULL, 'LearningRecord', 1, 0, 'C', '0', '0', 'geekyan:learningrecord:list', 'log', 'admin', sysdate(), '', NULL, '学习记录管理菜单');

-- 二级菜单：文档管理
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2008, '文档管理', 2000, 8, 'document', 'geekyan/document/index', NULL, 'PdfDocument', 1, 0, 'C', '0', '0', 'geekyan:document:list', 'documentation', 'admin', sysdate(), '', NULL, '文档管理菜单');

-- 二级菜单：阅读笔记管理
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2009, '阅读笔记', 2000, 9, 'readingnote', 'geekyan/readingnote/index', NULL, 'ReadingNote', 1, 0, 'C', '0', '0', 'geekyan:readingnote:list', 'read', 'admin', sysdate(), '', NULL, '阅读笔记管理菜单');

-- 二级菜单：反馈管理
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2010, '反馈管理', 2000, 10, 'feedback', 'geekyan/feedback/index', NULL, 'Feedback', 1, 0, 'C', '0', '0', 'geekyan:feedback:list', 'form', 'admin', sysdate(), '', NULL, '反馈管理菜单');

-- =============================================
-- 三级按钮权限：生词本管理按钮
-- =============================================
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2011, '生词本查询', 2001, 1, '', NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'geekyan:wordbook:query', '#', 'admin', sysdate(), '', NULL, '');
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2012, '生词本删除', 2001, 2, '', NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'geekyan:wordbook:remove', '#', 'admin', sysdate(), '', NULL, '');
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2013, '生词本导出', 2001, 3, '', NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'geekyan:wordbook:export', '#', 'admin', sysdate(), '', NULL, '');

-- 长难句管理按钮
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2021, '长难句查询', 2002, 1, '', NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'geekyan:longsentence:query', '#', 'admin', sysdate(), '', NULL, '');
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2022, '长难句删除', 2002, 2, '', NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'geekyan:longsentence:remove', '#', 'admin', sysdate(), '', NULL, '');
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2023, '长难句导出', 2002, 3, '', NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'geekyan:longsentence:export', '#', 'admin', sysdate(), '', NULL, '');

-- AI记录本按钮
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2031, 'AI记录查询', 2003, 1, '', NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'geekyan:ainote:query', '#', 'admin', sysdate(), '', NULL, '');
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2032, 'AI记录删除', 2003, 2, '', NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'geekyan:ainote:remove', '#', 'admin', sysdate(), '', NULL, '');
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2033, 'AI记录导出', 2003, 3, '', NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'geekyan:ainote:export', '#', 'admin', sysdate(), '', NULL, '');

-- 会话记录按钮
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2041, '会话查询', 2004, 1, '', NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'geekyan:chatsession:query', '#', 'admin', sysdate(), '', NULL, '');
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2042, '会话删除', 2004, 2, '', NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'geekyan:chatsession:remove', '#', 'admin', sysdate(), '', NULL, '');
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2043, '会话导出', 2004, 3, '', NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'geekyan:chatsession:export', '#', 'admin', sysdate(), '', NULL, '');

-- 聊天消息按钮
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2051, '消息查询', 2005, 1, '', NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'geekyan:chatmessage:query', '#', 'admin', sysdate(), '', NULL, '');
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2052, '消息删除', 2005, 2, '', NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'geekyan:chatmessage:remove', '#', 'admin', sysdate(), '', NULL, '');
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2053, '消息导出', 2005, 3, '', NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'geekyan:chatmessage:export', '#', 'admin', sysdate(), '', NULL, '');

-- 复习任务按钮
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2061, '复习任务查询', 2006, 1, '', NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'geekyan:reviewtask:query', '#', 'admin', sysdate(), '', NULL, '');
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2062, '复习任务删除', 2006, 2, '', NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'geekyan:reviewtask:remove', '#', 'admin', sysdate(), '', NULL, '');
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2063, '复习任务导出', 2006, 3, '', NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'geekyan:reviewtask:export', '#', 'admin', sysdate(), '', NULL, '');

-- 学习记录按钮
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2071, '学习记录查询', 2007, 1, '', NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'geekyan:learningrecord:query', '#', 'admin', sysdate(), '', NULL, '');
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2072, '学习记录删除', 2007, 2, '', NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'geekyan:learningrecord:remove', '#', 'admin', sysdate(), '', NULL, '');
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2073, '学习记录导出', 2007, 3, '', NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'geekyan:learningrecord:export', '#', 'admin', sysdate(), '', NULL, '');

-- 文档管理按钮
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2081, '文档查询', 2008, 1, '', NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'geekyan:document:query', '#', 'admin', sysdate(), '', NULL, '');
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2082, '文档删除', 2008, 2, '', NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'geekyan:document:remove', '#', 'admin', sysdate(), '', NULL, '');
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2083, '文档导出', 2008, 3, '', NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'geekyan:document:export', '#', 'admin', sysdate(), '', NULL, '');

-- 阅读笔记按钮
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2091, '阅读笔记查询', 2009, 1, '', NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'geekyan:readingnote:query', '#', 'admin', sysdate(), '', NULL, '');
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2092, '阅读笔记删除', 2009, 2, '', NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'geekyan:readingnote:remove', '#', 'admin', sysdate(), '', NULL, '');
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2093, '阅读笔记导出', 2009, 3, '', NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'geekyan:readingnote:export', '#', 'admin', sysdate(), '', NULL, '');

-- 反馈管理按钮
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2101, '反馈查询', 2010, 1, '', NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'geekyan:feedback:query', '#', 'admin', sysdate(), '', NULL, '');
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2102, '反馈修改', 2010, 2, '', NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'geekyan:feedback:edit', '#', 'admin', sysdate(), '', NULL, '');
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2103, '反馈删除', 2010, 3, '', NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'geekyan:feedback:remove', '#', 'admin', sysdate(), '', NULL, '');
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
VALUES (2104, '反馈导出', 2010, 4, '', NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'geekyan:feedback:export', '#', 'admin', sysdate(), '', NULL, '');

-- =============================================
-- 为 admin 角色（role_id=1）分配所有极研管理菜单权限
-- =============================================
INSERT INTO sys_role_menu (role_id, menu_id) VALUES
(1, 2000), (1, 2001), (1, 2002), (1, 2003), (1, 2004), (1, 2005),
(1, 2006), (1, 2007), (1, 2008), (1, 2009), (1, 2010),
(1, 2011), (1, 2012), (1, 2013),
(1, 2021), (1, 2022), (1, 2023),
(1, 2031), (1, 2032), (1, 2033),
(1, 2041), (1, 2042), (1, 2043),
(1, 2051), (1, 2052), (1, 2053),
(1, 2061), (1, 2062), (1, 2063),
(1, 2071), (1, 2072), (1, 2073),
(1, 2081), (1, 2082), (1, 2083),
(1, 2091), (1, 2092), (1, 2093),
(1, 2101), (1, 2102), (1, 2103), (1, 2104);
