package com.lucky.ai.agent.execute;

import com.lucky.ai.config.ConditionalOnAiEnabled;
import com.lucky.ai.service.IAiToolInvocationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 启动时回收审批通过后中断执行的工具调用记录
 * <p>
 * 审批通过后由进程同步执行工具并回写结果，进程崩溃或重启时回写不会发生，
 * 记录会永久停在「已通过」中间态，既看不出是否执行过，也无法再次处理。
 * 启动时统一把超过宽限时间仍未回写的记录置为执行失败并写明原因。
 * <p>
 * 回收失败不能拖垮启动，仅记录错误日志。
 *
 * @author lucky
 */
@Slf4j
@ConditionalOnAiEnabled
@Component
@RequiredArgsConstructor
public class ToolApprovalStartupRecovery implements ApplicationRunner {

    private final IAiToolInvocationService invocationService;

    @Override
    public void run(ApplicationArguments args) {
        try {
            invocationService.recoverStaleApproved();
        } catch (Exception e) {
            log.error("启动时回收残留的已通过审批记录失败", e);
        }
    }

}
