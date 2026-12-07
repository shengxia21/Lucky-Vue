package com.lucky.ai.mapper;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiMcpServer;
import com.lucky.ai.domain.bo.AiMcpServerBo;
import com.lucky.ai.domain.vo.AiMcpServerVo;
import com.lucky.common.core.constant.SystemConstants;
import com.lucky.common.mybatis.core.mapper.BaseMapperPlus;
import com.lucky.common.mybatis.core.query.QueryBuilder;

import java.util.List;

/**
 * AI MCP 服务数据层
 *
 * @author lucky
 */
public interface AiMcpServerMapper extends BaseMapperPlus<AiMcpServer, AiMcpServerVo> {

    /**
     * 分页查询 MCP 服务列表
     *
     * @param page 分页参数
     * @param bo   查询条件
     * @return MCP 服务分页数据
     */
    default Page<AiMcpServerVo> selectPageMcpList(Page<AiMcpServer> page, AiMcpServerBo bo) {
        return this.selectVoPage(page, QueryBuilder.lambda(AiMcpServer.class)
            .likeIfText(AiMcpServer::getServerName, bo.getServerName())
            .likeIfText(AiMcpServer::getServerCode, bo.getServerCode())
            .eqIfText(AiMcpServer::getTransport, bo.getTransport())
            .eqIfText(AiMcpServer::getStatus, bo.getStatus())
            .orderByDesc(AiMcpServer::getCreateTime)
            .build());
    }

    /**
     * 查询启用中的 MCP 服务列表，用于智能体配置页下拉选择
     *
     * @return MCP 服务列表
     */
    default List<AiMcpServerVo> selectMcpList() {
        return this.selectVoList(QueryBuilder.lambda(AiMcpServer.class)
            .eq(AiMcpServer::getStatus, SystemConstants.NORMAL)
            .orderByDesc(AiMcpServer::getCreateTime)
            .build());
    }

    /**
     * 统计 MCP 服务编码占用数量
     *
     * @param serverCode 服务编码
     * @param excludeId  需排除的服务ID，新增时传 null
     * @return 占用数量
     */
    default long countByServerCode(String serverCode, Long excludeId) {
        return this.selectCount(QueryBuilder.lambda(AiMcpServer.class)
            .eq(AiMcpServer::getServerCode, serverCode)
            .ne(excludeId != null, AiMcpServer::getServerId, excludeId)
            .build());
    }

}
