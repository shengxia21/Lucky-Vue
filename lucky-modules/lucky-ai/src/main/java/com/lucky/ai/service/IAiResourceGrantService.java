package com.lucky.ai.service;

import com.lucky.ai.domain.bo.AiResourceGrantBo;
import com.lucky.ai.domain.vo.AiResourceGrantVo;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.mybatis.core.page.PageQuery;

import java.util.List;

/**
 * AI 资源授权服务
 *
 * @author lucky
 */
public interface IAiResourceGrantService {

    /**
     * 分页查询授权列表
     *
     * @param bo        查询条件，可按资源类型、资源ID、授权对象类型过滤
     * @param pageQuery 分页参数
     * @return 授权分页结果
     */
    PageResult<AiResourceGrantVo> queryPage(AiResourceGrantBo bo, PageQuery pageQuery);

    /**
     * 查询某个资源已配置的授权
     *
     * @param resourceType 资源类型
     * @param resourceId   资源ID
     * @return 启用中的授权列表
     */
    List<AiResourceGrantVo> queryByResource(String resourceType, Long resourceId);

    /**
     * 覆盖式保存某资源的角色授权
     * <p>
     * 传空列表表示清空授权，该资源回到「未配置 = 不限制」的状态。
     *
     * @param resourceType 资源类型
     * @param resourceId   资源ID
     * @param roleIds      角色ID列表
     * @return 是否成功
     */
    Boolean saveRoleGrants(String resourceType, Long resourceId, List<Long> roleIds);

    /**
     * 批量删除授权
     *
     * @param grantIds 授权ID数组
     * @return 是否成功
     */
    Boolean deleteByIds(Long[] grantIds);

}
