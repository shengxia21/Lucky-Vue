package com.lucky.ai.domain.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 资源授权列表项
 * <p>
 * 资源授权页按资源维度分页展示，每一项带上该资源已授权的角色与用户，
 * 避免「先选中资源才知道授权给了谁」。角色/用户名称由前端用下拉数据回填，
 * 这里只返回ID，避免后端为了拼名称再依赖系统模块。
 *
 * @author lucky
 */
@Data
public class AiResourceGrantItemVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 资源ID
     */
    private Long resourceId;

    /**
     * 资源名称，模型会带上模型标识便于区分
     */
    private String resourceName;

    /**
     * 已授权的角色ID
     */
    private List<Long> roleIds;

    /**
     * 已授权的用户ID
     */
    private List<Long> userIds;

}
