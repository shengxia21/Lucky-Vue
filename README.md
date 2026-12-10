<h1 align="center" style="margin: 30px 0 30px; font-weight: bold;">Lucky-Vue</h1>
<h4 align="center">基于 SpringBoot + LangChain4j 的企业级 AI 应用开发底座</h4>
<p align="center">
	<a href="https://gitee.com/fushengxuyu/lucky-vue/stargazers"><img src="https://gitee.com/fushengxuyu/lucky-vue/badge/star.svg?theme=dark"></a>
	<a href="https://gitee.com/fushengxuyu/lucky-vue"><img src="https://img.shields.io/badge/lucky-v1.0.0--alpha.6-brightgreen.svg"></a>
	<a href="https://gitee.com/fushengxuyu/lucky-vue/blob/master/LICENSE"><img src="https://img.shields.io/github/license/mashape/apistatus.svg"></a>
</p>

> **当前进度**： AI 内核、RAG、工具与智能体、治理（资源授权 / 配额与成本 / 双链路审计 / 效果评测）均已落地，「模型接入 → 知识库 → 检索问答 → 智能体编排 → 治理计量」链路可完整运行。
>
> 本项目不追求"又一个 AI 聊天产品"，而是解决 AI 能力在企业内部**接得进、管得住、算得清**三个问题。

## 为什么做这个项目

企业落地 AI 的瓶颈，通常不是模型不够聪明，而是：

- 不知道谁在用哪个模型、花了多少钱
- Agent 调了什么工具、看了哪些数据，事后查不到
- 知识库没有按部门隔离，权限形同虚设
- 换了模型版本线上就崩，没有降级也没有回滚

这些问题的答案不在模型层，在**工程与治理层**。本项目基于成熟的后台管理体系（RBAC、组织架构、数据权限、审计日志）向上延伸 AI 能力，让 AI 能被 IT 部门真正管起来。

## 能力现状

|     模块     | 能力 | 状态 |
|:----------:|------|:---:|
|  **基础底座**  | RBAC 权限、组织架构、部门数据权限、字典、定时任务、OSS、代码生成 | 已实现 |
|  **模型管理**  | 多厂商接入（OpenAI 兼容协议）、对话/向量模型分类、密钥管理、连通性测试（含向量维度校验） | 已实现 |
|  **模型网关**  | 场景化路由、故障降级链、Token 计量、调用日志、SSE 流式输出 | 已实现 |
|  **知识管理**  | 文档解析（PDF/DOCX/TXT/MD）、句子边界分片、向量化、混合检索（向量 + 关键词 RRF）、引用溯源、可见范围过滤（列表与检索统一） | 已实现 |
|  **企业治理**  | 运营概览（按时间范围聚合调用、成本、场景、模型、配额、审批、知识库与评测）、模型调用与工具调用双链路审计（用户、部门、场景、模型/工具、Token、耗时、状态）、高风险工具审批、资源级授权（模型 / 智能体 / 知识库 × 角色 / 用户）、三层配额与成本核算（用户 / 部门 / 全局 × 日 / 月，超限拦截）、评测中心（数据集 / 用例 / 批次 / 明细；关键词 + 引用双维度评分，输出通过率、引用命中率、平均耗时与单次成本） | 已实现 |
|  **工具管理**  | 工具注册（HTTP 接口 / 本地 Bean / MCP 工具）、MCP 服务接入（HTTP 与 stdio）、参数定义、风险分级、高风险人工审批、调用审计 | 已实现 |
|  **智能体**   | 模型 / 工具 / 知识库动态装配、多轮工具调用、SSE 流式输出、知识库检索、人工确认、Token 计量 | 已实现 |

状态说明：`已实现` 可直接使用 ／ `部分实现` 有基础能力、尚未闭环 ／ `规划中` 尚未开始

已知缺口（尚未实现）：模型调用限流、检索重排（rerank）、会话持久化与多轮记忆、审批结果回填会话、扫描件 OCR。

## 🚀 快速体验

### 在线演示

|   平台   | 地址  | 账号 |
|:------:|-----|---|
| 管理后台 | 暂无（见下方本地部署） | admin / admin123 |

AI 能力以两种方式对外提供：管理后台内的对话、知识库、检索测试、智能体与治理（授权 / 配额 / 审计 / 评测）页面，以及标准 HTTP / SSE 接口（`/ai/chat`、`/ai/rag`、`/ai/agent/chat`）。业务系统直接对接接口即可，无需另建用户端。

### 项目源码

| 项目模块     | GitHub 仓库                                          | Gitee 仓库                                             | GitCode 仓库                                             |
|----------|----------------------------------------------------|------------------------------------------------------|--------------------------------------------------------|
| 🔧 后端服务  | [lucky-vue](https://github.com/shengxia21/Lucky-Vue.git)   | [lucky-vue](https://gitee.com/fushengxuyu/lucky-vue.git)       | [lucky-vue](https://gitcode.com/aimoyudexiaoyu/lucky-vue.git)       |
| 🛠️ 管理后台 | [lucky-admin](https://github.com/shengxia21/Lucky-admin.git) | [lucky-admin](https://gitee.com/fushengxuyu/lucky-admin.git) | [lucky-admin](https://gitcode.com/aimoyudexiaoyu/lucky-admin.git) |

## 🛠️ 技术架构

### 核心框架
- **后端架构**：Spring Boot 4 + LangChain4j
- **数据存储**：MySQL 8.0 + Redis + PostgreSQL 17 (pgvector)
- **前端技术**：Vue 3 + pinia + element-plus + ts
- **安全认证**：Sa-Token + JWT 双重保障
- **实时通信**：SSE 流式响应

## 环境要求

- **Java 21+**: 核心运行环境
- **Maven 3.9+**：项目构建工具
- **MySQL 8.0+**：数据库
- **Redis 8.0+**：缓存数据库
- **PostgreSQL 17+ (pgvector)**：向量检索，知识库功能所需（需安装 pgvector 扩展）

## 🐳 部署方式

本项目提供两种部署方式：

### 方式一：Docker 容器化部署

使用 `docker-compose.yml` 可以一键启动所有服务

```bash
# 需自行查看script目录下的docker脚本文件，并根据实际情况修改
```

### 方式二：本地部署

如果您需要从源码构建后端服务，请按照以下步骤操作：

#### 第一步：部署后端服务

```bash
# 1.在mysql中创建lucky-vue数据库

# 2.运行script目录下的sql脚本文件

# 3.修改application-dev.yml文件，配置redis、业务库与向量库连接信息

# 4.PostgreSQL 需安装 pgvector 扩展（本地环境为 PostgreSQL 17），首次启动自动建表与索引

# 5.启动后端服务
# 后端服务地址: http://localhost:8080
```

#### 第二步：部署管理端

```bash
# 进入管理端项目目录
cd lucky-admin

# 安装依赖（或使用npm install）
pnpm install --registry=https://registry.npmmirror.com

# 启动服务（或使用npm run dev）
pnpm run dev

# 访问管理端
# 地址: http://localhost:80
```

### 服务端口说明

| 服务 | 本地部署端口 | 说明 |
|------|--------|------|
| 管理端 | 80     | 管理后台访问地址 |
| 后端服务 | 8080   | 后端 API 服务 |
| MySQL | 3308   | 数据库服务 |
| Redis | 6379   | 缓存服务 |
| PostgreSQL | 5432 | 向量数据库服务 |

## 历史版本截图

以下截图来自 `v1.0.0-alpha`（master 分支）的旧版 AI 模块，与当前 `LangChain4j` 分支的实现已不一致，仅作历史参考。

<table>
    <tr>
        <td><img src=".image/AI对话1.png"/></td>
        <td><img src=".image/AI对话2.png"/></td>
    </tr>
    <tr>
        <td><img src=".image/AI角色对话1.png"/></td>
        <td><img src=".image/AI角色对话2.png"/></td>
    </tr>
    <tr>
        <td><img src=".image/API密钥.png"/></td>
        <td><img src=".image/模型配置.png"/></td>
    </tr>
</table>

## 🙏 特别鸣谢

感谢以下优秀的开源项目为本项目提供支持：
- [RuoYi-Vue-Plus](https://gitee.com/dromara/RuoYi-Vue-Plus.git) - 基于SpringBoot的Java快速开发框架
