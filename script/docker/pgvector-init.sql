-- lucky-ai 向量库初始化脚本
-- 仅在数据卷首次创建时执行

CREATE EXTENSION IF NOT EXISTS vector;

-- 查看是否安装成功
-- SELECT * FROM pg_extension WHERE extname = 'vector';
