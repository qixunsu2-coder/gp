-- Clean unused GeekYan business tables.
-- Verified on 2026-06-08:
-- - error_record: no backend entity/service/controller/mapper usage; live table has 0 rows.
-- - user_collect: no project code usage; live table has 0 rows.

USE geekyan;

DROP TABLE IF EXISTS user_collect;
DROP TABLE IF EXISTS error_record;
