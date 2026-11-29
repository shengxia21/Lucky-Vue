package com.lucky.ai.domain.bo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * AI 资源授权保存对象
 * <p>
 * 一次提交某个资源的全部授权对象，后端按覆盖式保存：
 * 先清空该资源的授权，再写入本次提交的角色与用户。
 * 分成两个接口分别保存角色和用户会导致「先保存角色、用户被清空」这类互相覆盖的问题。
 *
 * @author lucky
 */
@Data
public class AiResourceGrantSaveBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 资源类型（model/agent/kb）
     */
    @NotBlank(message = "资源类型不能为空")
    private String resourceType;

    /**
     * 资源ID
     */
    @NotNull(message = "资源ID不能为空")
    private Long resourceId;

    /**
     * 授权角色ID，为空表示不按角色限制
     */
    private List<Long> roleIds;

    /**
     * 授权用户ID，用于临时放开或个别场景
     */
    private List<Long> userIds;

}
