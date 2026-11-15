package com.lucky.ai.service;

import com.lucky.ai.domain.bo.AiToolInvocationBo;
import com.lucky.ai.domain.vo.AiToolInvocationVo;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.mybatis.core.page.PageQuery;

/**
 * AI 工具调用审批服务
 *
 * @author lucky
 */
public interface IAiToolInvocationService {

    /**
     * 分页查询工具调用记录
     *
     * @param bo        查询条件：智能体ID精确、工具编码精确、状态精确、链路标识精确
     * @param pageQuery 分页参数
     * @return 调用记录分页数据
     */
    PageResult<AiToolInvocationVo> queryPage(AiToolInvocationBo bo, PageQuery pageQuery);

    /**
     * 审批通过并立即执行工具
     *
     * @param invocationId 调用记录ID
     * @param remark       审批意见
     * @return 是否成功
     */
    Boolean approve(Long invocationId, String remark);

    /**
     * 审批拒绝
     *
     * @param invocationId 调用记录ID
     * @param remark       审批意见
     * @return 是否成功
     */
    Boolean reject(Long invocationId, String remark);

}
