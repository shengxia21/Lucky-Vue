-- ----------------------------
-- Lucky AI 模块表结构
-- 版本：1.1.0
-- 说明：
--   1. 菜单只在 sys_menu 中声明，具体权限由角色在「角色管理」中分配。
--   2. 超级管理员（superadmin，角色 ID 1761300000000000001）默认拥有全部权限，
--      因此本脚本不向 sys_role_menu 写入超管授权记录。
--   3. 如需给普通角色默认开放，请显式指定普通角色 ID（如演示角色 1761300000000000003），
--      不要使用超管 ID。
-- ----------------------------

-- ----------------------------
-- 1、AI 厂商表
-- ----------------------------
drop table if exists ai_provider;
create table ai_provider (
    provider_id       bigint(20)      not null                   comment '厂商ID',
    provider_code     varchar(64)     not null                   comment '厂商编码',
    provider_name     varchar(64)     not null                   comment '厂商名称',
    base_url          varchar(255)    not null                   comment '接口地址',
    protocol          varchar(32)     default 'openai'           comment '协议类型（openai）',
    status            char(1)         default '0'                comment '状态（0正常 1停用）',
    sort_order        int(4)          default 0                  comment '排序',
    create_dept       bigint(20)      default null               comment '创建部门',
    create_by         bigint(20)      default null               comment '创建者',
    create_time       datetime                                   comment '创建时间',
    update_by         bigint(20)      default null               comment '更新者',
    update_time       datetime                                   comment '更新时间',
    remark            varchar(500)    default null               comment '备注',
    primary key (provider_id),
    unique key uk_provider_code (provider_code)
) engine=innodb comment = 'AI厂商表';

-- ----------------------------
-- 2、AI 模型表
-- ----------------------------
drop table if exists ai_model;
create table ai_model (
    model_id          bigint(20)      not null                   comment '模型ID',
    provider_id       bigint(20)      not null                   comment '厂商ID',
    model_name        varchar(128)    not null                   comment '显示名称',
    model_key         varchar(128)    not null                   comment '模型标识',
    model_type        varchar(32)     default 'chat'             comment '类型（chat/embedding/rerank/image）',
    context_window    int(11)         default null               comment '上下文长度',
    support_stream    char(1)         default '1'                comment '支持流式（0否 1是）',
    support_tool      char(1)         default '0'                comment '支持工具调用（0否 1是）',
    support_vision    char(1)         default '0'                comment '支持多模态（0否 1是）',
    temperature       decimal(3,2)    default null               comment '默认温度',
    max_tokens        int(11)         default null               comment '最大输出Token',
    dimension         int(11)         default null               comment '向量维度（embedding 模型专用）',
    status            char(1)         default '0'                comment '状态（0正常 1停用）',
    sort_order        int(4)          default 0                  comment '排序',
    create_dept       bigint(20)      default null               comment '创建部门',
    create_by         bigint(20)      default null               comment '创建者',
    create_time       datetime                                   comment '创建时间',
    update_by         bigint(20)      default null               comment '更新者',
    update_time       datetime                                   comment '更新时间',
    remark            varchar(500)    default null               comment '备注',
    primary key (model_id),
    key idx_provider (provider_id)
) engine=innodb comment = 'AI模型表';

-- ----------------------------
-- 3、AI 密钥表
-- ----------------------------
drop table if exists ai_api_key;
create table ai_api_key (
    key_id            bigint(20)      not null                   comment '密钥ID',
    provider_id       bigint(20)      not null                   comment '厂商ID',
    key_name          varchar(128)    not null                   comment '密钥名称',
    api_key           varchar(512)    not null                   comment '访问密钥（支持加密存储）',
    status            char(1)         default '0'                comment '状态（0正常 1停用）',
    create_dept       bigint(20)      default null               comment '创建部门',
    create_by         bigint(20)      default null               comment '创建者',
    create_time       datetime                                   comment '创建时间',
    update_by         bigint(20)      default null               comment '更新者',
    update_time       datetime                                   comment '更新时间',
    remark            varchar(500)    default null               comment '备注',
    primary key (key_id),
    key idx_provider (provider_id)
) engine=innodb comment = 'AI密钥表';

-- ----------------------------
-- 4、AI 模型路由表
-- ----------------------------
drop table if exists ai_model_route;
create table ai_model_route (
    route_id           bigint(20)     not null                   comment '路由ID',
    scene              varchar(64)    not null                   comment '场景标识',
    scene_name         varchar(128)   default null               comment '场景名称',
    primary_model_id   bigint(20)     not null                   comment '主模型ID',
    fallback_model_ids varchar(500)   default null               comment '备用模型ID，英文逗号分隔',
    status             char(1)        default '0'                comment '状态（0正常 1停用）',
    create_dept        bigint(20)     default null               comment '创建部门',
    create_by          bigint(20)     default null               comment '创建者',
    create_time        datetime                                  comment '创建时间',
    update_by          bigint(20)     default null               comment '更新者',
    update_time        datetime                                  comment '更新时间',
    remark             varchar(500)   default null               comment '备注',
    primary key (route_id),
    unique key uk_scene (scene)
) engine=innodb comment = 'AI模型路由表';

-- ----------------------------
-- 5、AI 调用日志表
-- ----------------------------
drop table if exists ai_invocation_log;
create table ai_invocation_log (
    log_id            bigint(20)      not null                   comment '日志ID',
    trace_id          varchar(64)     default null               comment '链路标识',
    user_id           bigint(20)      default null               comment '用户ID',
    dept_id           bigint(20)      default null               comment '部门ID',
    scene             varchar(64)     default null               comment '业务场景',
    provider_id       bigint(20)      default null               comment '厂商ID',
    model_id          bigint(20)      default null               comment '模型ID',
    model_key         varchar(128)    default null               comment '模型标识',
    prompt_tokens     int(11)         default 0                  comment '输入Token',
    completion_tokens int(11)         default 0                  comment '输出Token',
    total_tokens      int(11)         default 0                  comment '总Token',
    latency_ms        bigint(20)      default 0                  comment '耗时（毫秒）',
    status            char(1)         default '0'                comment '状态（0成功 1失败）',
    error_msg         varchar(1000)   default null               comment '失败原因',
    create_time       datetime                                   comment '创建时间',
    primary key (log_id),
    key idx_create_time (create_time),
    key idx_user (user_id),
    key idx_model (model_id)
) engine=innodb comment = 'AI调用日志表';

-- ----------------------------
-- 初始化-厂商
-- ----------------------------
insert into ai_provider values(2100000000000000001, 'deepseek', 'DeepSeek', 'https://api.deepseek.com/v1', 'openai', '0', 1, null, null, sysdate(), null, null, '深度求索');
insert into ai_provider values(2100000000000000002, 'qwen', '通义千问', 'https://dashscope.aliyuncs.com/compatible-mode/v1', 'openai', '0', 2, null, null, sysdate(), null, null, '阿里云百炼');
insert into ai_provider values(2100000000000000003, 'zhipu', '智谱 AI', 'https://open.bigmodel.cn/api/paas/v4', 'openai', '0', 3, null, null, sysdate(), null, null, 'GLM 系列');

-- ----------------------------
-- 初始化-模型
-- 说明：模型标识取各厂商 2026-11 在售主力版本
--   DeepSeek  deepseek-flash（V4.1-Flash）
--   通义千问  qwen3.8-flash（3.8 代际，旗舰可换 qwen3.8-max）
--   智谱      glm-5.3
-- 三家默认开启思考模式，max_tokens 需预留推理 token，故不低于 8192
-- ----------------------------
insert into ai_model values(2200000000000000001, 2100000000000000001, 'DeepSeek V4.1 Flash', 'deepseek-flash', 'chat', 1048576, '1', '1', '1', 0.70, 8192, null, '0', 1, null, null, sysdate(), null, null, '通用对话，默认思考模式');
insert into ai_model values(2200000000000000002, 2100000000000000002, '通义千问 3.8 Flash', 'qwen3.8-flash', 'chat', 1048576, '1', '1', '1', 0.70, 8192, null, '0', 2, null, null, sysdate(), null, null, '通用对话，旗舰可换 qwen3.8-max');
insert into ai_model values(2200000000000000003, 2100000000000000003, 'GLM-5.3', 'glm-5.3', 'chat', 1048576, '1', '1', '0', 0.70, 8192, null, '0', 3, null, null, sysdate(), null, null, '通用对话，默认思考模式');
-- 向量模型：RAG 知识库依赖，维度必须与模型实际输出一致，否则写入向量表会失败
insert into ai_model values(2200000000000000004, 2100000000000000002, '通义千问 3.7 文本向量', 'qwen3.7-text-embedding-flash', 'embedding', 8192, '0', '0', '0', null, null, 1024, '0', 4, null, null, sysdate(), null, null, 'RAG 知识库默认向量模型，1024 维');

-- ----------------------------
-- 初始化-默认路由（chat 场景，DeepSeek 主用，通义与智谱兜底）
-- ----------------------------
insert into ai_model_route values(2300000000000000001, 'chat', '通用对话', 2200000000000000001, '2200000000000000002,2200000000000000003', '0', null, null, sysdate(), null, null, '默认对话链路');

-- ----------------------------
-- 6、AI 管理菜单
-- ----------------------------
insert into sys_menu values(2400000000000000001, 'AI 应用', 0, 2, 'ai', null, '', 'N', 'Y', 'M', '0', '0', '', 'chart', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI 能力目录');

insert into sys_menu values(2400000000000000100, '厂商管理', 2400000000000000001, 1, 'provider', 'ai/provider/index', '', 'N', 'Y', 'C', '0', '0', 'ai:provider:list', 'company', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI厂商菜单');
insert into sys_menu values(2400000000000000101, '厂商查询', 2400000000000000100, 1, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:provider:query', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000102, '厂商新增', 2400000000000000100, 2, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:provider:add', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000103, '厂商修改', 2400000000000000100, 3, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:provider:edit', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000104, '厂商删除', 2400000000000000100, 4, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:provider:remove', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');

insert into sys_menu values(2400000000000000200, '模型管理', 2400000000000000001, 2, 'model', 'ai/model/index', '', 'N', 'Y', 'C', '0', '0', 'ai:model:list', 'component', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI模型菜单');
insert into sys_menu values(2400000000000000201, '模型查询', 2400000000000000200, 1, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:model:query', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000202, '模型新增', 2400000000000000200, 2, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:model:add', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000203, '模型修改', 2400000000000000200, 3, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:model:edit', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000204, '模型删除', 2400000000000000200, 4, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:model:remove', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000205, '连通测试', 2400000000000000200, 5, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:model:test', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');

insert into sys_menu values(2400000000000000300, '密钥管理', 2400000000000000001, 3, 'key', 'ai/key/index', '', 'N', 'Y', 'C', '0', '0', 'ai:key:list', 'password', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI密钥菜单');
insert into sys_menu values(2400000000000000301, '密钥新增', 2400000000000000300, 1, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:key:add', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000302, '密钥修改', 2400000000000000300, 2, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:key:edit', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000303, '密钥删除', 2400000000000000300, 3, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:key:remove', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');

insert into sys_menu values(2400000000000000400, '路由管理', 2400000000000000001, 4, 'route', 'ai/route/index', '', 'N', 'Y', 'C', '0', '0', 'ai:route:list', 'guide', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI路由菜单');
insert into sys_menu values(2400000000000000401, '路由新增', 2400000000000000400, 1, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:route:add', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000402, '路由修改', 2400000000000000400, 2, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:route:edit', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000403, '路由删除', 2400000000000000400, 3, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:route:remove', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');

insert into sys_menu values(2400000000000000500, '调用日志', 2400000000000000001, 5, 'log', 'ai/log/index', '', 'N', 'Y', 'C', '0', '0', 'ai:log:list', 'documentation', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI调用日志菜单');

insert into sys_menu values(2400000000000000600, '对话测试', 2400000000000000001, 0, 'chat', 'ai/chat/index', '', 'N', 'Y', 'C', '0', '0', '', 'message', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI对话演示页');

-- ----------------------------
-- 7、AI 业务字典
-- ----------------------------
insert into sys_dict_type values(2415000000000000001, '模型类型', 'ai_model_type', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI 模型能力类型');
insert into sys_dict_type values(2415000000000000002, '厂商协议', 'ai_provider_protocol', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI 厂商接口协议');
insert into sys_dict_type values(2415000000000000003, '调用状态', 'ai_invocation_status', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI 调用结果状态');
insert into sys_dict_type values(2415000000000000004, '知识库可见范围', 'ai_kb_scope_type', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI 知识库可见范围');
insert into sys_dict_type values(2415000000000000005, '文档解析状态', 'ai_doc_parse_status', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI 知识库文档解析状态');

insert into sys_dict_data values(2416000000000000001, 1, '对话', 'chat', 'ai_model_type', '', 'primary', 'Y', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '对话模型');
insert into sys_dict_data values(2416000000000000002, 2, '向量', 'embedding', 'ai_model_type', '', 'success', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '向量模型');
insert into sys_dict_data values(2416000000000000003, 3, '重排（规划中）', 'rerank', 'ai_model_type', '', 'warning', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '重排模型，规划中，当前无调用链');
insert into sys_dict_data values(2416000000000000004, 4, '绘图（规划中）', 'image', 'ai_model_type', '', 'info', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '绘图模型，规划中，当前无调用链');
insert into sys_dict_data values(2416000000000000005, 1, 'OpenAI 兼容', 'openai', 'ai_provider_protocol', '', 'primary', 'Y', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'OpenAI 兼容协议');
insert into sys_dict_data values(2416000000000000006, 1, '成功', '0', 'ai_invocation_status', '', 'success', 'Y', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '调用成功');
insert into sys_dict_data values(2416000000000000007, 2, '失败', '1', 'ai_invocation_status', '', 'danger', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '调用失败');
insert into sys_dict_data values(2416000000000000008, 1, '全员可见', '0', 'ai_kb_scope_type', '', 'primary', 'Y', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '所有用户可见');
insert into sys_dict_data values(2416000000000000009, 2, '指定部门', '1', 'ai_kb_scope_type', '', 'warning', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '仅指定部门可见');
insert into sys_dict_data values(2416000000000000010, 3, '仅创建人', '2', 'ai_kb_scope_type', '', 'info', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '仅创建人本人可见');
insert into sys_dict_data values(2416000000000000011, 1, '待解析', '0', 'ai_doc_parse_status', '', 'info', 'Y', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '已上传待解析');
insert into sys_dict_data values(2416000000000000012, 2, '解析中', '1', 'ai_doc_parse_status', '', 'warning', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '正在解析与向量化');
insert into sys_dict_data values(2416000000000000013, 3, '已就绪', '2', 'ai_doc_parse_status', '', 'success', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '解析完成可检索');
insert into sys_dict_data values(2416000000000000014, 4, '失败', '3', 'ai_doc_parse_status', '', 'danger', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '解析失败');


-- ----------------------------
-- 8、AI 知识库表（P1）
-- ----------------------------
drop table if exists ai_knowledge_base;
create table ai_knowledge_base (
    kb_id              bigint(20)     not null                   comment '知识库ID',
    kb_name            varchar(128)   not null                   comment '知识库名称',
    embedding_model_id bigint(20)     not null                   comment '向量模型ID',
    dimension          int(11)        default 1024               comment '向量维度',
    chunk_size         int(11)        default 500                comment '分片长度',
    chunk_overlap      int(11)        default 80                 comment '分片重叠长度',
    top_k              int(11)        default 5                  comment '召回数量',
    scope_type         char(1)        default '0'                comment '可见范围（0全员 1指定部门 2仅创建人）',
    dept_ids           varchar(500)   default null               comment '可见部门ID，英文逗号分隔',
    status             char(1)        default '0'                comment '状态（0正常 1停用）',
    create_dept        bigint(20)     default null               comment '创建部门',
    create_by          bigint(20)     default null               comment '创建者',
    create_time        datetime                                  comment '创建时间',
    update_by          bigint(20)     default null               comment '更新者',
    update_time        datetime                                  comment '更新时间',
    remark             varchar(500)   default null               comment '备注',
    primary key (kb_id)
) engine=innodb comment = 'AI知识库表';

-- ----------------------------
-- 9、AI 知识库文档表
-- ----------------------------
drop table if exists ai_document;
create table ai_document (
    doc_id             bigint(20)     not null                   comment '文档ID',
    kb_id              bigint(20)     not null                   comment '知识库ID',
    doc_name           varchar(255)   not null                   comment '文档名称',
    file_type          varchar(32)    default null               comment '文件类型',
    file_size          bigint(20)     default 0                  comment '文件大小（字节）',
    oss_id             bigint(20)     default null               comment '对象存储ID',
    storage_path       varchar(500)   default null               comment '本地存储路径',
    parse_status       char(1)        default '0'                comment '解析状态（0待解析 1解析中 2成功 3失败）',
    chunk_count        int(11)        default 0                  comment '分片数量',
    char_count         int(11)        default 0                  comment '字符数量',
    error_msg          varchar(1000)  default null               comment '失败原因',
    create_dept        bigint(20)     default null               comment '创建部门',
    create_by          bigint(20)     default null               comment '创建者',
    create_time        datetime                                  comment '创建时间',
    update_by          bigint(20)     default null               comment '更新者',
    update_time        datetime                                  comment '更新时间',
    remark             varchar(500)   default null               comment '备注',
    primary key (doc_id),
    key idx_kb (kb_id)
) engine=innodb comment = 'AI知识库文档表';

-- ----------------------------
-- 10、知识库菜单
-- ----------------------------
insert into sys_menu values(2400000000000000700, '知识库', 2400000000000000001, 1, 'knowledge', 'ai/knowledge/index', '', 'N', 'Y', 'C', '0', '0', 'ai:kb:list', 'documentation', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI知识库菜单');
insert into sys_menu values(2400000000000000701, '知识库新增', 2400000000000000700, 1, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:kb:add', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000702, '知识库修改', 2400000000000000700, 2, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:kb:edit', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000703, '知识库删除', 2400000000000000700, 3, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:kb:remove', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000704, '文档上传', 2400000000000000700, 4, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:kb:upload', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000705, '检索测试', 2400000000000000700, 5, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:kb:search', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');

insert into sys_menu values(2400000000000000800, '知识库问答', 2400000000000000001, 2, 'rag', 'ai/rag/index', '', 'N', 'Y', 'C', '0', '0', '', 'message', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'RAG知识库问答');

