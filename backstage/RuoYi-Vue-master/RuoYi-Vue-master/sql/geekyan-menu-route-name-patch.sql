-- 修复极研后台菜单 route_name，避免若依 Vue3 tags-view/keep-alive 切换后内容区空白。
-- 适用于已经导入过 geekyan-menu.sql 的数据库。

UPDATE sys_menu SET route_name = 'Geekyan' WHERE menu_id = 2000;
UPDATE sys_menu SET route_name = 'WordBook' WHERE menu_id = 2001;
UPDATE sys_menu SET route_name = 'LongSentence' WHERE menu_id = 2002;
UPDATE sys_menu SET route_name = 'AiNote' WHERE menu_id = 2003;
UPDATE sys_menu SET route_name = 'ChatSession' WHERE menu_id = 2004;
UPDATE sys_menu SET route_name = 'ChatMessage' WHERE menu_id = 2005;
UPDATE sys_menu SET route_name = 'ReviewTask' WHERE menu_id = 2006;
UPDATE sys_menu SET route_name = 'LearningRecord' WHERE menu_id = 2007;
UPDATE sys_menu SET route_name = 'PdfDocument' WHERE menu_id = 2008;
UPDATE sys_menu SET route_name = 'ReadingNote' WHERE menu_id = 2009;
UPDATE sys_menu SET route_name = 'Feedback' WHERE menu_id = 2010;
