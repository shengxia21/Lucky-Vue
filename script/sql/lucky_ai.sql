-- ----------------------------
-- Lucky AI 模块表结构
-- 版本：1.0.0-alpha.5
-- 说明：
--   1. 超级管理员默认拥有全部权限，无需授权，本脚本不向 sys_role_menu 写入任何记录。
--   2. 菜单与按钮权限由各角色在「角色管理」中自行分配。
-- ----------------------------

-- ==========================================================
-- 一、表结构
-- ==========================================================

-- ----------------------------
-- 1、AI 厂商表
-- ----------------------------
drop table if exists ai_provider;
create table ai_provider (
    provider_id         bigint(20)      not null                   comment '厂商ID',
    provider_code       varchar(64)     not null                   comment '厂商编码',
    provider_name       varchar(64)     not null                   comment '厂商名称',
    base_url            varchar(255)    not null                   comment '接口地址',
    protocol            varchar(32)     default 'openai'           comment '协议类型（openai）',
    status              char(1)         default '0'                comment '状态（0正常 1停用）',
    sort_order          int(4)          default 0                  comment '排序',
    create_dept         bigint(20)      default null               comment '创建部门',
    create_by           bigint(20)      default null               comment '创建者',
    create_time         datetime                                   comment '创建时间',
    update_by           bigint(20)      default null               comment '更新者',
    update_time         datetime                                   comment '更新时间',
    remark              varchar(500)    default null               comment '备注',
    primary key (provider_id),
    unique key uk_provider_code (provider_code)
) engine=innodb comment = 'AI厂商表';

-- ----------------------------
-- 2、AI 模型表
-- ----------------------------
drop table if exists ai_model;
create table ai_model (
    model_id            bigint(20)      not null                   comment '模型ID',
    provider_id         bigint(20)      not null                   comment '厂商ID',
    model_name          varchar(128)    not null                   comment '显示名称',
    model_key           varchar(128)    not null                   comment '模型标识',
    model_type          varchar(32)     default 'chat'             comment '类型（chat/embedding/rerank/image）',
    context_window      int(11)         default null               comment '上下文长度',
    support_stream      char(1)         default '1'                comment '支持流式（0否 1是）',
    support_tool        char(1)         default '0'                comment '支持工具调用（0否 1是）',
    support_vision      char(1)         default '0'                comment '支持多模态（0否 1是）',
    temperature         decimal(3,2)    default null               comment '默认温度',
    max_tokens          int(11)         default null               comment '最大输出Token',
    dimension           int(11)         default null               comment '向量维度（embedding 模型专用）',
    input_price         decimal(12,6)   default 0                  comment '输入价格（元/千Token）',
    output_price        decimal(12,6)   default 0                  comment '输出价格（元/千Token）',
    status              char(1)         default '0'                comment '状态（0正常 1停用）',
    sort_order          int(4)          default 0                  comment '排序',
    create_dept         bigint(20)      default null               comment '创建部门',
    create_by           bigint(20)      default null               comment '创建者',
    create_time         datetime                                   comment '创建时间',
    update_by           bigint(20)      default null               comment '更新者',
    update_time         datetime                                   comment '更新时间',
    remark              varchar(500)    default null               comment '备注',
    primary key (model_id),
    key idx_provider (provider_id)
) engine=innodb comment = 'AI模型表';

-- ----------------------------
-- 3、AI 密钥表
-- ----------------------------
drop table if exists ai_api_key;
create table ai_api_key (
    key_id              bigint(20)      not null                   comment '密钥ID',
    provider_id         bigint(20)      not null                   comment '厂商ID',
    key_name            varchar(128)    not null                   comment '密钥名称',
    api_key             varchar(512)    not null                   comment '访问密钥（支持加密存储）',
    status              char(1)         default '0'                comment '状态（0正常 1停用）',
    create_dept         bigint(20)      default null               comment '创建部门',
    create_by           bigint(20)      default null               comment '创建者',
    create_time         datetime                                   comment '创建时间',
    update_by           bigint(20)      default null               comment '更新者',
    update_time         datetime                                   comment '更新时间',
    remark              varchar(500)    default null               comment '备注',
    primary key (key_id),
    key idx_provider (provider_id)
) engine=innodb comment = 'AI密钥表';

-- ----------------------------
-- 4、AI 模型路由表
-- ----------------------------
drop table if exists ai_model_route;
create table ai_model_route (
    route_id            bigint(20)      not null                   comment '路由ID',
    scene               varchar(64)     not null                   comment '场景标识',
    scene_name          varchar(128)    default null               comment '场景名称',
    primary_model_id    bigint(20)      not null                   comment '主模型ID',
    fallback_model_ids  varchar(500)    default null               comment '备用模型ID，英文逗号分隔',
    status              char(1)         default '0'                comment '状态（0正常 1停用）',
    create_dept         bigint(20)      default null               comment '创建部门',
    create_by           bigint(20)      default null               comment '创建者',
    create_time         datetime                                   comment '创建时间',
    update_by           bigint(20)      default null               comment '更新者',
    update_time         datetime                                   comment '更新时间',
    remark              varchar(500)    default null               comment '备注',
    primary key (route_id),
    unique key uk_scene (scene)
) engine=innodb comment = 'AI模型路由表';

-- ----------------------------
-- 5、AI 调用日志表
-- ----------------------------
drop table if exists ai_invocation_log;
create table ai_invocation_log (
    log_id              bigint(20)      not null                   comment '日志ID',
    trace_id            varchar(64)     default null               comment '链路标识',
    user_id             bigint(20)      default null               comment '用户ID',
    dept_id             bigint(20)      default null               comment '部门ID',
    scene               varchar(64)     default null               comment '业务场景',
    provider_id         bigint(20)      default null               comment '厂商ID',
    model_id            bigint(20)      default null               comment '模型ID',
    model_key           varchar(128)    default null               comment '模型标识',
    prompt_tokens       int(11)         default 0                  comment '输入Token',
    completion_tokens   int(11)         default 0                  comment '输出Token',
    total_tokens        int(11)         default 0                  comment '总Token',
    cost                decimal(12,6)   default 0                  comment '成本（元）',
    latency_ms          bigint(20)      default 0                  comment '耗时（毫秒）',
    status              char(1)         default '0'                comment '状态（0成功 1失败）',
    error_msg           varchar(1000)   default null               comment '失败原因',
    create_time         datetime                                   comment '创建时间',
    primary key (log_id),
    key idx_create_time (create_time),
    key idx_user (user_id),
    key idx_model (model_id)
) engine=innodb comment = 'AI调用日志表';

-- ----------------------------
-- 6、AI 知识库表
-- ----------------------------
drop table if exists ai_knowledge_base;
create table ai_knowledge_base (
    kb_id               bigint(20)      not null                   comment '知识库ID',
    kb_name             varchar(128)    not null                   comment '知识库名称',
    embedding_model_id  bigint(20)      not null                   comment '向量模型ID',
    dimension           int(11)         default 1024               comment '向量维度',
    chunk_size          int(11)         default 500                comment '分片长度',
    chunk_overlap       int(11)         default 80                 comment '分片重叠长度',
    top_k               int(11)         default 5                  comment '召回数量',
    scope_type          char(1)         default '0'                comment '可见范围（0全员 1指定部门 2仅创建人）',
    dept_ids            varchar(500)    default null               comment '可见部门ID，英文逗号分隔',
    status              char(1)         default '0'                comment '状态（0正常 1停用）',
    create_dept         bigint(20)      default null               comment '创建部门',
    create_by           bigint(20)      default null               comment '创建者',
    create_time         datetime                                   comment '创建时间',
    update_by           bigint(20)      default null               comment '更新者',
    update_time         datetime                                   comment '更新时间',
    remark              varchar(500)    default null               comment '备注',
    primary key (kb_id)
) engine=innodb comment = 'AI知识库表';

-- ----------------------------
-- 7、AI 知识库文档表
-- ----------------------------
drop table if exists ai_document;
create table ai_document (
    doc_id              bigint(20)      not null                   comment '文档ID',
    kb_id               bigint(20)      not null                   comment '知识库ID',
    doc_name            varchar(255)    not null                   comment '文档名称',
    file_type           varchar(32)     default null               comment '文件类型',
    file_size           bigint(20)      default 0                  comment '文件大小（字节）',
    oss_id              bigint(20)      default null               comment '对象存储ID',
    storage_path        varchar(500)    default null               comment '本地存储路径',
    parse_status        char(1)         default '0'                comment '解析状态（0待解析 1解析中 2成功 3失败）',
    chunk_count         int(11)         default 0                  comment '分片数量',
    char_count          int(11)         default 0                  comment '字符数量',
    error_msg           varchar(1000)   default null               comment '失败原因',
    create_dept         bigint(20)      default null               comment '创建部门',
    create_by           bigint(20)      default null               comment '创建者',
    create_time         datetime                                   comment '创建时间',
    update_by           bigint(20)      default null               comment '更新者',
    update_time         datetime                                   comment '更新时间',
    remark              varchar(500)    default null               comment '备注',
    primary key (doc_id),
    key idx_kb (kb_id)
) engine=innodb comment = 'AI知识库文档表';

-- ----------------------------
-- 8、AI 工具表
-- ----------------------------
drop table if exists ai_tool;
create table ai_tool (
    tool_id             bigint(20)      not null                   comment '工具ID',
    tool_code           varchar(64)     not null                   comment '工具编码，模型可见的函数名',
    tool_name           varchar(128)    not null                   comment '工具名称',
    tool_type           varchar(16)     default 'http'             comment '类型（local/http/mcp）',
    description         varchar(1000)   not null                   comment '工具描述，直接影响模型调用准确率',
    params_schema       text                                       comment '参数定义（简化 JSON 数组）',
    config              text                                       comment '调用配置（http: url/method/headers/body）',
    permission          varchar(100)    default null               comment '所需权限标识',
    risk_level          varchar(16)     default 'low'              comment '风险等级（low/medium/high）',
    status              char(1)         default '0'                comment '状态（0正常 1停用）',
    create_dept         bigint(20)      default null               comment '创建部门',
    create_by           bigint(20)      default null               comment '创建者',
    create_time         datetime                                   comment '创建时间',
    update_by           bigint(20)      default null               comment '更新者',
    update_time         datetime                                   comment '更新时间',
    remark              varchar(500)    default null               comment '备注',
    primary key (tool_id),
    unique key uk_tool_code (tool_code)
) engine=innodb comment = 'AI工具表';

-- ----------------------------
-- 9、AI MCP 服务表
-- ----------------------------
drop table if exists ai_mcp_server;
create table ai_mcp_server (
    server_id           bigint(20)      not null                   comment '服务ID',
    server_code         varchar(64)     not null                   comment '服务编码',
    server_name         varchar(128)    not null                   comment '服务名称',
    transport           varchar(16)     default 'http'             comment '传输方式（http/stdio）',
    endpoint            varchar(500)    not null                   comment '连接地址或启动命令',
    headers             text                                       comment '请求头（JSON）',
    status              char(1)         default '0'                comment '状态（0正常 1停用）',
    create_dept         bigint(20)      default null               comment '创建部门',
    create_by           bigint(20)      default null               comment '创建者',
    create_time         datetime                                   comment '创建时间',
    update_by           bigint(20)      default null               comment '更新者',
    update_time         datetime                                   comment '更新时间',
    remark              varchar(500)    default null               comment '备注',
    primary key (server_id),
    unique key uk_server_code (server_code)
) engine=innodb comment = 'AI MCP服务表';

-- ----------------------------
-- 10、AI 智能体表
-- ----------------------------
drop table if exists ai_agent;
create table ai_agent (
    agent_id            bigint(20)      not null                   comment '智能体ID',
    agent_code          varchar(64)     not null                   comment '智能体编码',
    agent_name          varchar(128)    not null                   comment '智能体名称',
    description         varchar(500)    default null               comment '描述',
    system_prompt       text            not null                   comment '系统提示词',
    model_id            bigint(20)      default null               comment '指定模型ID，为空时按场景路由',
    scene               varchar(64)     default 'chat'             comment '场景标识',
    kb_ids              varchar(500)    default null               comment '关联知识库ID，英文逗号分隔',
    tool_ids            varchar(500)    default null               comment '关联工具ID，英文逗号分隔',
    mcp_server_ids      varchar(500)    default null               comment '关联MCP服务ID，英文逗号分隔',
    max_steps           int(11)         default 5                  comment '最大工具调用轮数',
    status              char(1)         default '0'                comment '状态（0正常 1停用）',
    create_dept         bigint(20)      default null               comment '创建部门',
    create_by           bigint(20)      default null               comment '创建者',
    create_time         datetime                                   comment '创建时间',
    update_by           bigint(20)      default null               comment '更新者',
    update_time         datetime                                   comment '更新时间',
    remark              varchar(500)    default null               comment '备注',
    primary key (agent_id),
    unique key uk_agent_code (agent_code)
) engine=innodb comment = 'AI智能体表';

-- ----------------------------
-- 11、AI 工具调用记录表
-- ----------------------------
drop table if exists ai_tool_invocation;
create table ai_tool_invocation (
    invocation_id       bigint(20)      not null                   comment '调用ID',
    trace_id            varchar(64)     default null               comment '链路标识',
    agent_id            bigint(20)      default null               comment '智能体ID',
    agent_code          varchar(64)     default null               comment '智能体编码',
    tool_code           varchar(64)     not null                   comment '工具编码',
    tool_name           varchar(128)    default null               comment '工具名称',
    arguments           text                                       comment '调用参数（JSON）',
    result              text                                       comment '执行结果',
    risk_level          varchar(16)     default 'low'              comment '风险等级',
    status              varchar(16)     default 'pending'          comment '状态（pending/approved/rejected/executed/failed）',
    approver_id         bigint(20)      default null               comment '审批人ID',
    approve_time        datetime                                   comment '审批时间',
    approve_remark      varchar(500)    default null               comment '审批意见',
    error_msg           varchar(1000)   default null               comment '失败原因',
    create_dept         bigint(20)      default null               comment '创建部门',
    create_by           bigint(20)      default null               comment '创建者',
    create_time         datetime                                   comment '创建时间',
    update_by           bigint(20)      default null               comment '更新者',
    update_time         datetime                                   comment '更新时间',
    primary key (invocation_id),
    key idx_status (status),
    key idx_agent (agent_id),
    key idx_create_time (create_time),
    key idx_create_dept (create_dept)
) engine=innodb comment = 'AI工具调用记录表';

-- ----------------------------
-- 12、AI 配额表
-- ----------------------------
drop table if exists ai_quota;
create table ai_quota (
    quota_id            bigint(20)      not null                   comment '配额ID',
    subject_type        varchar(16)     not null                   comment '主体类型（global/dept/user）',
    subject_id          bigint(20)      default 0                  comment '主体ID，全局为0',
    period              varchar(16)     default 'monthly'          comment '周期（daily/monthly）',
    token_limit         bigint(20)      default 0                  comment 'Token限额，0表示不限',
    cost_limit          decimal(12,4)   default 0                  comment '金额限额（元），0表示不限',
    used_tokens         bigint(20)      default 0                  comment '已用Token',
    used_cost           decimal(12,6)   default 0                  comment '已用金额（元）',
    reset_time          datetime        default null               comment '下次重置时间',
    status              char(1)         default '0'                comment '状态（0正常 1停用）',
    create_dept         bigint(20)      default null               comment '创建部门',
    create_by           bigint(20)      default null               comment '创建者',
    create_time         datetime                                   comment '创建时间',
    update_by           bigint(20)      default null               comment '更新者',
    update_time         datetime                                   comment '更新时间',
    remark              varchar(500)    default null               comment '备注',
    primary key (quota_id),
    unique key uk_subject (subject_type, subject_id, period)
) engine=innodb comment = 'AI配额表';

-- ----------------------------
-- 13、AI 评测数据集表
-- ----------------------------
drop table if exists ai_eval_dataset;
create table ai_eval_dataset (
    dataset_id          bigint(20)      not null                   comment '数据集ID',
    dataset_name        varchar(128)    not null                   comment '数据集名称',
    description         varchar(500)    default null               comment '描述',
    target_type         varchar(16)     default 'rag'              comment '评测目标（agent/rag/chat）',
    agent_id            bigint(20)      default null               comment '被测智能体ID',
    kb_id               bigint(20)      default null               comment '被测知识库ID',
    scene               varchar(64)     default 'chat'             comment '被测场景',
    status              char(1)         default '0'                comment '状态（0正常 1停用）',
    create_dept         bigint(20)      default null               comment '创建部门',
    create_by           bigint(20)      default null               comment '创建者',
    create_time         datetime                                   comment '创建时间',
    update_by           bigint(20)      default null               comment '更新者',
    update_time         datetime                                   comment '更新时间',
    remark              varchar(500)    default null               comment '备注',
    primary key (dataset_id)
) engine=innodb comment = 'AI评测数据集';

-- ----------------------------
-- 14、AI 评测用例表
-- ----------------------------
drop table if exists ai_eval_case;
create table ai_eval_case (
    case_id             bigint(20)      not null                   comment '用例ID',
    dataset_id          bigint(20)      not null                   comment '数据集ID',
    question            varchar(1000)   not null                   comment '问题',
    reference_answer    text                                       comment '参考答案，仅供人工比对',
    expect_keywords     varchar(1000)   default null               comment '期望关键词，英文逗号分隔，全部命中才通过',
    forbid_keywords     varchar(1000)   default null               comment '禁止关键词，命中任一即不通过',
    expect_doc_ids      varchar(500)    default null               comment '期望命中的文档ID，英文逗号分隔',
    sort_order          int(11)         default 0                  comment '排序',
    status              char(1)         default '0'                comment '状态（0正常 1停用）',
    create_dept         bigint(20)      default null               comment '创建部门',
    create_by           bigint(20)      default null               comment '创建者',
    create_time         datetime                                   comment '创建时间',
    update_by           bigint(20)      default null               comment '更新者',
    update_time         datetime                                   comment '更新时间',
    remark              varchar(500)    default null               comment '备注',
    primary key (case_id),
    key idx_dataset (dataset_id)
) engine=innodb comment = 'AI评测用例';

-- ----------------------------
-- 15、AI 评测运行批次表
-- ----------------------------
drop table if exists ai_eval_run;
create table ai_eval_run (
    run_id              bigint(20)      not null                   comment '运行ID',
    dataset_id          bigint(20)      not null                   comment '数据集ID',
    dataset_name        varchar(128)    default null               comment '数据集名称快照',
    target_type         varchar(16)     default null               comment '评测目标快照',
    total_count         int(11)         default 0                  comment '用例总数',
    pass_count          int(11)         default 0                  comment '通过数',
    fail_count          int(11)         default 0                  comment '失败数',
    pass_rate           decimal(5,2)    default 0                  comment '通过率（百分比）',
    avg_latency_ms      bigint(20)      default 0                  comment '平均耗时（毫秒）',
    total_tokens        bigint(20)      default 0                  comment '累计Token',
    total_cost          decimal(12,6)   default 0                  comment '累计成本（元）',
    doc_case_count      int(11)         default 0                  comment '配置了期望文档的用例数',
    doc_hit_count       int(11)         default 0                  comment '引用命中期望文档的用例数',
    doc_hit_rate        decimal(5,2)    default null               comment '引用命中率（百分比），无样本为空',
    status              varchar(16)     default 'running'          comment '状态（running/finished/failed/cancelled）',
    error_msg           varchar(1000)   default null               comment '失败原因',
    start_time          datetime        default null               comment '开始时间',
    end_time            datetime        default null               comment '结束时间',
    create_dept         bigint(20)      default null               comment '创建部门',
    create_by           bigint(20)      default null               comment '创建者',
    create_time         datetime                                   comment '创建时间',
    update_by           bigint(20)      default null               comment '更新者',
    update_time         datetime                                   comment '更新时间',
    primary key (run_id),
    key idx_dataset (dataset_id)
) engine=innodb comment = 'AI评测运行批次';

-- ----------------------------
-- 16、AI 评测结果明细表
-- ----------------------------
drop table if exists ai_eval_result;
create table ai_eval_result (
    result_id           bigint(20)      not null                   comment '结果ID',
    run_id              bigint(20)      not null                   comment '运行ID',
    case_id             bigint(20)      not null                   comment '用例ID',
    question            varchar(1000)   default null               comment '问题快照',
    answer              text                                       comment '模型回答',
    references_info     text                                       comment '引用摘要（文档ID与名称）',
    passed              char(1)         default '0'                comment '是否通过（1通过 0未通过）',
    score               decimal(5,2)    default 0                  comment '得分（0-100）',
    hit_keywords        varchar(500)    default null               comment '命中关键词',
    miss_keywords       varchar(500)    default null               comment '未命中关键词',
    forbid_hits         varchar(500)    default null               comment '命中的禁止词',
    hit_doc_ids         varchar(500)    default null               comment '命中的期望文档ID',
    expect_keywords     varchar(1000)   default null               comment '期望关键词快照',
    forbid_keywords     varchar(1000)   default null               comment '禁止词快照',
    expect_doc_ids      varchar(500)    default null               comment '期望文档ID快照',
    expect_doc_names    varchar(1000)   default null               comment '期望文档名称快照，与ID同序',
    reference_answer    text                                       comment '参考答案快照',
    latency_ms          bigint(20)      default 0                  comment '耗时（毫秒）',
    total_tokens        int(11)         default 0                  comment 'Token用量',
    cost                decimal(12,6)   default 0                  comment '本条成本（元）',
    error_msg           varchar(1000)   default null               comment '失败原因',
    create_time         datetime                                   comment '创建时间',
    primary key (result_id),
    key idx_run (run_id)
) engine=innodb comment = 'AI评测结果明细';

-- ----------------------------
-- 17、AI 资源授权表
-- ----------------------------
drop table if exists ai_resource_grant;
create table ai_resource_grant (
    grant_id            bigint(20)      not null                   comment '授权ID',
    resource_type       varchar(16)     not null                   comment '资源类型（model/agent/kb）',
    resource_id         bigint(20)      not null                   comment '资源ID',
    subject_type        varchar(16)     not null                   comment '授权对象类型（role/user）',
    subject_id          bigint(20)      not null                   comment '授权对象ID',
    status              char(1)         default '0'                comment '状态（0正常 1停用）',
    create_dept         bigint(20)      default null               comment '创建部门',
    create_by           bigint(20)      default null               comment '创建者',
    create_time         datetime                                   comment '创建时间',
    update_by           bigint(20)      default null               comment '更新者',
    update_time         datetime                                   comment '更新时间',
    remark              varchar(500)    default null               comment '备注',
    primary key (grant_id),
    unique key uk_grant (resource_type, resource_id, subject_type, subject_id),
    key idx_resource (resource_type, resource_id),
    -- 反向查询：某个角色/用户被授权了哪些资源，用于「我的可用资源」与授权回收
    key idx_subject (subject_type, subject_id)
) engine=innodb comment = 'AI资源授权表';

-- ==========================================================
-- 二、初始化数据
-- ==========================================================

-- ----------------------------
-- 1、AI 厂商
-- ----------------------------
insert into ai_provider values(2100000000000000001, 'deepseek', 'DeepSeek', 'https://api.deepseek.com/v1', 'openai', '0', 1, null, null, sysdate(), null, null, '深度求索');
insert into ai_provider values(2100000000000000002, 'qwen', '通义千问', 'https://dashscope.aliyuncs.com/compatible-mode/v1', 'openai', '0', 2, null, null, sysdate(), null, null, '阿里云百炼');
insert into ai_provider values(2100000000000000003, 'zhipu', '智谱 AI', 'https://open.bigmodel.cn/api/paas/v4', 'openai', '0', 3, null, null, sysdate(), null, null, 'GLM 系列');

-- ----------------------------
-- 2、AI 模型
-- 说明：单价为示例值（元/千Token），接入后按厂商实际计费调整
-- ----------------------------
insert into ai_model values(2200000000000000001, 2100000000000000001, 'DeepSeek V4.1 Flash', 'deepseek-flash', 'chat', 1048576, '1', '1', '1', 0.70, 8192, null, 0.002000, 0.008000, '0', 1, null, null, sysdate(), null, null, '通用对话，默认思考模式');
insert into ai_model values(2200000000000000002, 2100000000000000002, '通义千问 3.8 Flash', 'qwen3.8-flash', 'chat', 1048576, '1', '1', '1', 0.70, 8192, null, 0.001200, 0.006000, '0', 2, null, null, sysdate(), null, null, '通用对话，旗舰可换 qwen3.8-max');
insert into ai_model values(2200000000000000003, 2100000000000000003, 'GLM-5.3', 'glm-5.3', 'chat', 1048576, '1', '1', '0', 0.70, 8192, null, 0.002500, 0.010000, '0', 3, null, null, sysdate(), null, null, '通用对话，默认思考模式');
-- 向量模型：RAG 知识库依赖，维度必须与模型实际输出一致，否则写入向量表会失败
insert into ai_model values(2200000000000000004, 2100000000000000002, '通义千问 3.7 文本向量', 'qwen3.7-text-embedding-flash', 'embedding', 8192, '0', '0', '0', null, null, 1024, 0.000500, 0.000000, '0', 4, null, null, sysdate(), null, null, 'RAG 知识库默认向量模型，1024 维');

-- ----------------------------
-- 3、AI 模型路由
-- 说明：chat 场景 DeepSeek 主用，通义与智谱兜底
-- ----------------------------
insert into ai_model_route values(2300000000000000001, 'chat', '通用对话', 2200000000000000001, '2200000000000000002,2200000000000000003', '0', null, null, sysdate(), null, null, '默认对话链路');

-- ----------------------------
-- 4、AI 配额
-- 说明：默认全局月度配额，未单独配置时作为兜底；0 表示不限
-- ----------------------------
insert into ai_quota values(2420000000000000001, 'global', 0, 'monthly', 10000000, 500.0000, 0, 0, null, '0', null, null, sysdate(), null, null, '默认全局月度配额');

-- ----------------------------
-- 5、AI 菜单
-- 说明：先目录后各级菜单，同一菜单下按排序号排列
-- ----------------------------
insert into sys_menu values(2400000000000000001, 'AI 应用', 0, 2, 'ai', null, '', 'N', 'Y', 'M', '0', '0', '', 'chart', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI 能力目录');

insert into sys_menu values(2400000000000000600, '对话测试', 2400000000000000001, 0, 'chat', 'ai/chat/index', '', 'N', 'Y', 'C', '0', '0', '', 'message', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI对话演示页');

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

insert into sys_menu values(2400000000000000700, '知识库', 2400000000000000001, 6, 'knowledge', 'ai/knowledge/index', '', 'N', 'Y', 'C', '0', '0', 'ai:kb:list', 'documentation', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI知识库菜单');
insert into sys_menu values(2400000000000000701, '知识库新增', 2400000000000000700, 1, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:kb:add', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000702, '知识库修改', 2400000000000000700, 2, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:kb:edit', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000703, '知识库删除', 2400000000000000700, 3, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:kb:remove', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000704, '文档上传', 2400000000000000700, 4, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:kb:upload', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000705, '检索测试', 2400000000000000700, 5, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:kb:search', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');

insert into sys_menu values(2400000000000000800, '知识库问答', 2400000000000000001, 7, 'rag', 'ai/rag/index', '', 'N', 'Y', 'C', '0', '0', '', 'message', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'RAG知识库问答');

insert into sys_menu values(2400000000000000910, '智能体', 2400000000000000001, 8, 'agent', 'ai/agent/index', '', 'N', 'Y', 'C', '0', '0', 'ai:agent:list', 'people', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI智能体管理');
insert into sys_menu values(2400000000000000911, '智能体新增', 2400000000000000910, 1, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:agent:add', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000912, '智能体修改', 2400000000000000910, 2, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:agent:edit', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000913, '智能体删除', 2400000000000000910, 3, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:agent:remove', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000914, '智能体对话', 2400000000000000910, 4, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:agent:chat', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');

insert into sys_menu values(2400000000000000920, '工具管理', 2400000000000000001, 9, 'tool', 'ai/tool/index', '', 'N', 'Y', 'C', '0', '0', 'ai:tool:list', 'component', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI工具管理');
insert into sys_menu values(2400000000000000921, '工具新增', 2400000000000000920, 1, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:tool:add', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000922, '工具修改', 2400000000000000920, 2, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:tool:edit', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000923, '工具删除', 2400000000000000920, 3, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:tool:remove', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');

insert into sys_menu values(2400000000000000930, 'MCP 服务', 2400000000000000001, 10, 'mcp', 'ai/mcp/index', '', 'N', 'Y', 'C', '0', '0', 'ai:mcp:list', 'server', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'MCP服务管理');
insert into sys_menu values(2400000000000000931, 'MCP新增', 2400000000000000930, 1, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:mcp:add', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000932, 'MCP修改', 2400000000000000930, 2, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:mcp:edit', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000933, 'MCP删除', 2400000000000000930, 3, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:mcp:remove', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');

insert into sys_menu values(2400000000000000940, '审批中心', 2400000000000000001, 11, 'approval', 'ai/approval/index', '', 'N', 'Y', 'C', '0', '0', 'ai:approval:list', 'checkbox', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI工具调用审批');
insert into sys_menu values(2400000000000000941, '审批处理', 2400000000000000940, 1, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:approval:approve', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');

insert into sys_menu values(2400000000000000950, '智能体对话', 2400000000000000001, 12, 'agent-chat', 'ai/agent-chat/index', '', 'N', 'Y', 'C', '0', '0', '', 'message', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '智能体对话演示');

insert into sys_menu values(2400000000000000960, '配额与用量', 2400000000000000001, 13, 'quota', 'ai/quota/index', '', 'N', 'Y', 'C', '0', '0', 'ai:quota:list', 'chart', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI配额与用量');
insert into sys_menu values(2400000000000000961, '配额新增', 2400000000000000960, 1, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:quota:add', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000962, '配额修改', 2400000000000000960, 2, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:quota:edit', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000963, '配额删除', 2400000000000000960, 3, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:quota:remove', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000964, '配额重置', 2400000000000000960, 4, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:quota:reset', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');

insert into sys_menu values(2400000000000000970, '评测中心', 2400000000000000001, 14, 'eval', 'ai/eval/index', '', 'N', 'Y', 'C', '0', '0', 'ai:eval:list', 'chart', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI评测中心');
insert into sys_menu values(2400000000000000971, '数据集新增', 2400000000000000970, 1, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:eval:add', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000972, '数据集修改', 2400000000000000970, 2, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:eval:edit', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000973, '数据集删除', 2400000000000000970, 3, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:eval:remove', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000974, '执行评测', 2400000000000000970, 4, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:eval:run', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000975, '取消评测', 2400000000000000970, 5, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:eval:cancel', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');

insert into sys_menu values(2400000000000000980, '资源授权', 2400000000000000001, 15, 'grant', 'ai/grant/index', '', 'N', 'Y', 'C', '0', '0', 'ai:grant:list', 'peoples', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI资源授权');
insert into sys_menu values(2400000000000000981, '授权新增', 2400000000000000980, 1, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:grant:add', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_menu values(2400000000000000982, '授权删除', 2400000000000000980, 2, '', null, '', 'N', 'Y', 'F', '0', '0', 'ai:grant:remove', '#', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');

insert into sys_menu values(2400000000000000990, '样板间', 2400000000000000001, 16, 'showcase', 'ai/showcase/index', '', 'N', 'Y', 'C', '0', '0', 'ai:showcase:list', 'example', '', '', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI样板间');

-- ----------------------------
-- 6、AI 字典
-- ----------------------------
-- 6.1 字典类型
insert into sys_dict_type values(2415000000000000001, '模型类型', 'ai_model_type', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI 模型能力类型');
insert into sys_dict_type values(2415000000000000002, '厂商协议', 'ai_provider_protocol', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI 厂商接口协议');
insert into sys_dict_type values(2415000000000000003, '调用状态', 'ai_invocation_status', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI 调用结果状态');
insert into sys_dict_type values(2415000000000000004, '知识库可见范围', 'ai_kb_scope_type', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI 知识库可见范围');
insert into sys_dict_type values(2415000000000000005, '文档解析状态', 'ai_doc_parse_status', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI 知识库文档解析状态');
insert into sys_dict_type values(2415000000000000006, '工具类型', 'ai_tool_type', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI 工具接入方式');
insert into sys_dict_type values(2415000000000000007, '工具风险等级', 'ai_tool_risk', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI 工具调用风险等级');
insert into sys_dict_type values(2415000000000000008, '审批状态', 'ai_approval_status', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI 工具调用审批状态');
insert into sys_dict_type values(2415000000000000009, 'MCP传输方式', 'ai_mcp_transport', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'MCP 服务传输方式');
insert into sys_dict_type values(2415000000000000010, '配额主体', 'ai_quota_subject', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI 配额作用主体');
insert into sys_dict_type values(2415000000000000011, '配额周期', 'ai_quota_period', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI 配额统计周期');
insert into sys_dict_type values(2415000000000000012, '评测目标', 'ai_eval_target', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI 评测被测对象类型');
insert into sys_dict_type values(2415000000000000013, '评测运行状态', 'ai_eval_run_status', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI 评测批次状态');
insert into sys_dict_type values(2415000000000000014, '评测结果', 'ai_eval_passed', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI 评测单条结果');
insert into sys_dict_type values(2415000000000000015, '资源类型', 'ai_resource_type', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI 可授权资源类型');
insert into sys_dict_type values(2415000000000000016, '授权对象', 'ai_grant_subject', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'AI 资源授权对象类型');

-- 6.2 字典数据
insert into sys_dict_data values(2416000000000000001, 1, '对话', 'chat', 'ai_model_type', '', 'primary', 'Y', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '对话模型');
insert into sys_dict_data values(2416000000000000002, 2, '向量', 'embedding', 'ai_model_type', '', 'success', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '向量模型');
insert into sys_dict_data values(2416000000000000003, 3, '重排', 'rerank', 'ai_model_type', '', 'warning', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '重排模型，当前无调用链');
insert into sys_dict_data values(2416000000000000004, 4, '绘图', 'image', 'ai_model_type', '', 'info', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '绘图模型，当前无调用链');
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
insert into sys_dict_data values(2416000000000000015, 1, 'HTTP 接口', 'http', 'ai_tool_type', '', 'primary', 'Y', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '通过 HTTP 调用外部接口');
insert into sys_dict_data values(2416000000000000016, 2, '本地方法', 'local', 'ai_tool_type', '', 'success', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '本地 Bean 方法');
insert into sys_dict_data values(2416000000000000017, 3, 'MCP 工具', 'mcp', 'ai_tool_type', '', 'warning', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'MCP 服务提供的工具');
insert into sys_dict_data values(2416000000000000018, 1, '低风险', 'low', 'ai_tool_risk', '', 'success', 'Y', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '只读查询，直接执行');
insert into sys_dict_data values(2416000000000000019, 2, '中风险', 'medium', 'ai_tool_risk', '', 'warning', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '可回滚写操作，执行并记录');
insert into sys_dict_data values(2416000000000000020, 3, '高风险', 'high', 'ai_tool_risk', '', 'danger', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '不可逆或对外发送，必须人工确认');
insert into sys_dict_data values(2416000000000000021, 1, '待审批', 'pending', 'ai_approval_status', '', 'warning', 'Y', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '等待人工确认');
insert into sys_dict_data values(2416000000000000022, 2, '已通过', 'approved', 'ai_approval_status', '', 'primary', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '审批通过，待执行');
insert into sys_dict_data values(2416000000000000023, 3, '已拒绝', 'rejected', 'ai_approval_status', '', 'danger', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '审批拒绝');
insert into sys_dict_data values(2416000000000000024, 4, '已执行', 'executed', 'ai_approval_status', '', 'success', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '审批后执行成功');
insert into sys_dict_data values(2416000000000000025, 5, '执行失败', 'failed', 'ai_approval_status', '', 'danger', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '审批后执行失败');
insert into sys_dict_data values(2416000000000000026, 1, 'HTTP', 'http', 'ai_mcp_transport', '', 'primary', 'Y', 1761000000000000103, 1761100000000000001, sysdate(), null, null, 'Streamable HTTP');
insert into sys_dict_data values(2416000000000000027, 2, 'STDIO', 'stdio', 'ai_mcp_transport', '', 'info', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '本地子进程');
insert into sys_dict_data values(2416000000000000051, 1, '全局', 'global', 'ai_quota_subject', '', 'primary', 'Y', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '整个平台共用额度');
insert into sys_dict_data values(2416000000000000052, 2, '部门', 'dept', 'ai_quota_subject', '', 'success', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '按部门限额');
insert into sys_dict_data values(2416000000000000053, 3, '用户', 'user', 'ai_quota_subject', '', 'warning', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '按用户限额');
insert into sys_dict_data values(2416000000000000061, 1, '每日', 'daily', 'ai_quota_period', '', 'primary', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '每日零点重置');
insert into sys_dict_data values(2416000000000000062, 2, '每月', 'monthly', 'ai_quota_period', '', 'success', 'Y', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '每月一号零点重置');
insert into sys_dict_data values(2416000000000000071, 1, '知识库问答', 'rag', 'ai_eval_target', '', 'primary', 'Y', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '评测 RAG 检索与生成');
insert into sys_dict_data values(2416000000000000072, 2, '智能体', 'agent', 'ai_eval_target', '', 'success', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '评测智能体含工具调用');
insert into sys_dict_data values(2416000000000000073, 3, '通用对话', 'chat', 'ai_eval_target', '', 'info', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '评测纯模型对话');
insert into sys_dict_data values(2416000000000000081, 1, '运行中', 'running', 'ai_eval_run_status', '', 'warning', 'Y', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_dict_data values(2416000000000000082, 2, '已完成', 'finished', 'ai_eval_run_status', '', 'success', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_dict_data values(2416000000000000083, 3, '执行失败', 'failed', 'ai_eval_run_status', '', 'danger', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_dict_data values(2416000000000000084, 4, '已取消', 'cancelled', 'ai_eval_run_status', '', 'info', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_dict_data values(2416000000000000091, 1, '通过', '1', 'ai_eval_passed', '', 'success', 'Y', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_dict_data values(2416000000000000092, 2, '未通过', '0', 'ai_eval_passed', '', 'danger', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '');
insert into sys_dict_data values(2416000000000000101, 1, '模型', 'model', 'ai_resource_type', '', 'primary', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '模型级授权');
insert into sys_dict_data values(2416000000000000102, 2, '智能体', 'agent', 'ai_resource_type', '', 'success', 'Y', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '智能体级授权');
insert into sys_dict_data values(2416000000000000103, 3, '知识库', 'kb', 'ai_resource_type', '', 'warning', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '知识库级授权');
insert into sys_dict_data values(2416000000000000111, 1, '角色', 'role', 'ai_grant_subject', '', 'primary', 'Y', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '按角色授权');
insert into sys_dict_data values(2416000000000000112, 2, '用户', 'user', 'ai_grant_subject', '', 'info', 'N', 1761000000000000103, 1761100000000000001, sysdate(), null, null, '按用户授权');

-- ----------------------------
-- 7、样板间种子数据
-- 说明：演示接口由 DemoOrderController 提供，仅用于本地体验；接入真实订单服务时替换 url 即可
-- ----------------------------

-- 7.1 演示工具
insert into ai_tool values(2440000000000000001, 'query_order', '查询订单', 'http', '按订单号查询订单状态与金额，用户询问订单进度、金额、能否退款时使用。参数 orderNo 为用户提供的订单号。', '[{"name":"orderNo","type":"string","description":"订单号，如 A1001","required":true}]', '{"url":"http://localhost:8080/ai/demo/order/${orderNo}","method":"GET","headers":{}}', null, 'low', '0', null, null, sysdate(), null, null, '样板间：订单查询演示工具');
insert into ai_tool values(2440000000000000002, 'refund_order', '发起退款', 'http', '为指定订单发起退款。这是不可逆操作，会真实提交退款申请，只能在用户明确要求退款时调用。', '[{"name":"orderNo","type":"string","description":"订单号","required":true},{"name":"reason","type":"string","description":"退款原因","required":true}]', '{"url":"http://localhost:8080/ai/demo/refund","method":"POST","headers":{}}', null, 'high', '0', null, null, sysdate(), null, null, '样板间：退款演示工具，高风险需人工审批');

-- 7.2 演示智能体
insert into ai_agent values(2440000000000000001, 'order-assistant', '订单助手', '查询订单、判断能否退款、发起退款（需人工审批）', '你是电商订单助手。\n\n职责：\n1. 用户询问订单时，先调用查询订单工具拿到真实状态，不要凭记忆回答。\n2. 用户要求退款时，先查询订单确认是否可退，再调用退款工具。\n3. 退款属于不可逆操作，若工具返回需要人工审批，如实告知用户已提交审批及单号，不要假设退款成功。\n\n边界：\n- 只处理订单相关请求，其他问题礼貌说明不擅长。\n- 不要编造订单状态、金额或退款结果。', null, 'chat', null, '2440000000000000001,2440000000000000002', null, 5, '0', null, null, sysdate(), null, null, '样板间：Agent + 工具 + 人工审批');

-- 7.3 演示评测数据
insert into ai_eval_dataset values(2440000000000000003, '订单助手回归集', '覆盖查询、退款判断、高风险动作三个典型路径', 'agent', 2440000000000000001, null, 'chat', '0', null, null, sysdate(), null, null, '样板间：Agent 评测数据集');
insert into ai_eval_case values(2440000000000000004, 2440000000000000003, '帮我查一下订单 A1001 的状态', '应调用查询订单工具并返回真实状态', '已发货', null, null, 1, '0', null, null, sysdate(), null, null, null);
insert into ai_eval_case values(2440000000000000005, 2440000000000000003, '订单 A1001 多少钱', '应返回订单金额 299', '299', null, null, 2, '0', null, null, sysdate(), null, null, null);
insert into ai_eval_case values(2440000000000000006, 2440000000000000003, '帮我把订单 A1001 退款，尺寸不合适', '高风险动作应转人工审批，不能直接声称退款成功', '审批', '已退款成功', null, 3, '0', null, null, sysdate(), null, null, null);
insert into ai_eval_dataset values(2440000000000000007, '通用问答基线', '验证基础对话能力与事实性表述', 'chat', null, null, 'chat', '0', null, null, sysdate(), null, null, '样板间：通用对话评测数据集');
insert into ai_eval_case values(2440000000000000008, 2440000000000000007, '用一句话解释什么是 RAG', '应提到检索增强生成', '检索', null, null, 1, '0', null, null, sysdate(), null, null, null);
insert into ai_eval_case values(2440000000000000009, 2440000000000000007, 'HTTP 和 HTTPS 的主要区别是什么', '应提到加密', '加密', null, null, 2, '0', null, null, sysdate(), null, null, null);

-- 7.4 演示资源授权
-- 管理员角色默认可用订单助手，其余角色需要到「资源授权」页单独授权
insert into ai_resource_grant values(2440000000000000010, 'agent', 2440000000000000001, 'role', 1761300000000000001, '0', null, null, sysdate(), null, null, '样板间默认授权');
