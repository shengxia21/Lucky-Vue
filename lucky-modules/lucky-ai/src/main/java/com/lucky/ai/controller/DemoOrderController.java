package com.lucky.ai.controller;

import com.lucky.common.core.domain.R;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 样板间演示接口
 * <p>
 * 只为了让「订单助手」场景开箱可演示：真实项目里这两个接口应由订单服务提供，
 * 这里用内存假数据替代，避免样板间依赖外部系统。
 * <p>
 * 注意：这是演示代码，没有真实业务逻辑与数据校验，不要接入生产。
 * 默认不注册，仅当 {@code lucky.ai.demo.enabled=true} 时生效（dev 环境已开启），
 * 避免生产环境暴露一个免登录的退款入口。
 *
 * @author lucky
 */
@RestController
@ConditionalOnProperty(prefix = "lucky.ai.demo", name = "enabled", havingValue = "true")
@RequestMapping("/ai/demo")
public class DemoOrderController {

    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final AtomicInteger refundSeq = new AtomicInteger(1000);

    /**
     * 查询订单
     *
     * @param orderNo 订单号
     */
    @GetMapping("/order/{orderNo}")
    public R<Map<String, Object>> queryOrder(@PathVariable String orderNo) {
        Map<String, Object> order = new LinkedHashMap<>();
        order.put("orderNo", orderNo);
        order.put("status", "已发货");
        order.put("amount", new BigDecimal("299.00"));
        order.put("productName", "无线键盘");
        order.put("createTime", "2026-11-20 10:12:00");
        order.put("canRefund", true);
        order.put("remark", "签收后 7 天内可申请无理由退款");
        return R.ok(order);
    }

    /**
     * 发起退款
     * <p>
     * 对应智能体里配置的「高风险」工具，默认需要人工审批后才会真正执行。
     *
     * @param body 退款参数：orderNo、reason
     */
    @PostMapping("/refund")
    public R<Map<String, Object>> refund(@RequestBody Map<String, Object> body) {
        String orderNo = String.valueOf(body.getOrDefault("orderNo", "UNKNOWN"));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("refundNo", "RF" + LocalDateTime.now().format(FORMATTER) + refundSeq.incrementAndGet());
        result.put("orderNo", orderNo);
        result.put("status", "已受理");
        result.put("reason", body.getOrDefault("reason", ""));
        result.put("expectArrival", "1-3 个工作日");
        return R.ok(result);
    }

}
