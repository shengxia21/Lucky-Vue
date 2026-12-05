package com.lucky.ai.service;

import com.lucky.ai.domain.bo.AiResourceGrantBo;
import com.lucky.ai.domain.bo.AiResourceGrantItemBo;
import com.lucky.ai.domain.bo.AiResourceGrantSaveBo;
import com.lucky.ai.domain.vo.AiResourceGrantExcludedVo;
import com.lucky.ai.domain.vo.AiResourceGrantItemVo;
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
     * 分页查询某类型的资源及其授权情况
     * <p>
     * 资源授权页的主列表：一行一个资源，带上已授权的角色与用户，
     * 不需要先选中资源才知道分配给了谁。
     *
     * @param bo 查询条件：资源类型、资源名称、是否只看已限定，以及分页参数
     * @return 资源分页结果，含授权对象ID
     */
    PageResult<AiResourceGrantItemVo> queryResourcePage(AiResourceGrantItemBo bo);

    /**
     * 覆盖式保存某资源的授权
     * <p>
     * 一次提交角色与用户两类对象：本次未提交的对象会被清空。
     * 全部为空表示清空授权，该资源回到「未配置 = 不限制」的状态。
     *
     * @param bo 资源与授权对象
     * @return 是否成功
     */
    Boolean saveGrants(AiResourceGrantSaveBo bo);

    /**
     * 查询不需要、也不允许被授权的对象
     * <p>
     * 超级管理员默认拥有全部资源的使用权限，授权页的角色、用户下拉都不应再把它列为可选项。
     *
     * @return 不允许被授权的角色ID与用户ID
     */
    AiResourceGrantExcludedVo queryExcludedSubjects();

    /**
     * 批量删除授权
     *
     * @param grantIds 授权ID数组
     * @return 是否成功
     */
    Boolean deleteByIds(Long[] grantIds);

}
