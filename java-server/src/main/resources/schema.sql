-- Compatibility entry point for the v2.1 schema.
-- Run this file from the project root with the mysql client so SOURCE paths resolve:
--   mysql -uroot -p < java-server/src/main/resources/schema.sql
SOURCE database/mysql/001_schema.sql;
SOURCE database/mysql/002_seed.sql;
