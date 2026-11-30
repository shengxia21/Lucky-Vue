package com.lucky.ai.domain.bo;

import com.lucky.common.mybatis.core.page.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * AI 资源授权列表查询对象
 * <p>
 * 资源授权页的主列表按资源维度分页展示，查询条件与分页参数放在一起，
 * 控制器与服务方法只暴露一个入参，避免参数列表越加越长。
 *
 * @author lucky
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class AiResourceGrantItemBo extends PageQuery {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 资源类型（model/agent/kb）
     */
    private String resourceType;

    /**
     * 资源名称，模糊匹配
     */
    private String resourceName;

    /**
     * 是否只看已配置授权的资源：1 是，其余不过滤
     */
    private Integer restricted;

}
