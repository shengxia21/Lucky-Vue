package com.lucky.gen.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.lucky.common.mybatis.core.mapper.BaseMapperPlus;
import com.lucky.gen.domain.GenTableColumn;

/**
 * 业务字段 数据层
 *
 * @author Lion Li
 */
@InterceptorIgnore(dataPermission = "true", tenantLine = "true")
public interface GenTableColumnMapper extends BaseMapperPlus<GenTableColumn, GenTableColumn> {

}
