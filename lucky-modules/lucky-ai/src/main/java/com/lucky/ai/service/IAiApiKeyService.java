package com.lucky.ai.service;

import com.lucky.ai.domain.bo.AiApiKeyBo;
import com.lucky.ai.domain.vo.AiApiKeyVo;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.mybatis.core.page.PageQuery;

import java.util.List;

/**
 * AI 密钥服务
 *
 * @author lucky
 */
public interface IAiApiKeyService {

    /**
     * 分页查询密钥，返回值中的密钥内容已脱敏
     *
     * @param bo        查询条件
     * @param pageQuery 分页参数
     * @return 密钥分页结果
     */
    PageResult<AiApiKeyVo> queryPage(AiApiKeyBo bo, PageQuery pageQuery);

    /**
     * 查询厂商下的启用密钥
     *
     * @param providerId 厂商ID
     * @return 密钥列表
     */
    List<AiApiKeyVo> queryList(Long providerId);

    /**
     * 新增密钥
     *
     * @param bo 密钥信息
     * @return 是否成功
     */
    Boolean insert(AiApiKeyBo bo);

    /**
     * 修改密钥，未传密钥内容时保留原值；变更后失效实例缓存
     *
     * @param bo 密钥信息
     * @return 是否成功
     */
    Boolean update(AiApiKeyBo bo);

    /**
     * 批量删除密钥，变更后失效实例缓存
     *
     * @param keyIds 密钥ID数组
     * @return 是否成功
     */
    Boolean deleteByIds(Long[] keyIds);

}
