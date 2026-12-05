package com.lucky.ai.domain.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 不需要、也不允许被授权的对象
 * <p>
 * 超级管理员账号和它的角色在授权判定侧是直接放行的，给它们配授权不会产生任何效果，
 * 只会让人误以为权限来自这条记录。授权页据此把它们从下拉里剔除。
 *
 * @author lucky
 */
@Data
public class AiResourceGrantExcludedVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 不允许被授权的角色ID
     */
    private List<Long> roleIds;

    /**
     * 不允许被授权的用户ID
     */
    private List<Long> userIds;

}
