package com.lucky.ai.service;

import com.lucky.ai.domain.bo.AiEvalCaseBo;
import com.lucky.ai.domain.vo.AiEvalCaseVo;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.mybatis.core.page.PageQuery;

/**
 * AI 评测用例服务 ai_eval_case
 * <p>
 * 用例归属数据集，用「期望关键词 + 禁止词 + 期望文档」而非逐字比对来判定通过，
 * 具体判定规则见 {@link com.lucky.ai.eval.EvalScorer}。
 *
 * @author lucky
 */
public interface IAiEvalCaseService {

    /**
     * 分页查询用例
     *
     * @param bo        查询条件，可按数据集、问题过滤
     * @param pageQuery 分页参数
     * @return 用例分页结果
     */
    PageResult<AiEvalCaseVo> queryPage(AiEvalCaseBo bo, PageQuery pageQuery);

    /**
     * 新增用例
     *
     * @param bo 用例信息
     * @return 是否成功
     */
    Boolean insert(AiEvalCaseBo bo);

    /**
     * 修改用例
     * <p>
     * 只影响后续批次，历史结果中已保存问题与回答快照，不受用例修改影响。
     *
     * @param bo 用例信息
     * @return 是否成功
     */
    Boolean update(AiEvalCaseBo bo);

    /**
     * 批量删除用例
     *
     * @param caseIds 用例ID数组
     * @return 是否成功
     */
    Boolean deleteByIds(Long[] caseIds);

}
