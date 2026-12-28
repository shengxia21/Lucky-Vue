package com.lucky.ai.lifecycle;

import com.lucky.ai.service.IAiEvalRunService;
import com.lucky.ai.config.ConditionalOnAiEnabled;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 启动时回收中断的评测批次
 * <p>
 * 评测任务只活在本进程的线程池里，进程退出（重启、崩溃、被 kill）时任务随之消失，
 * 但数据库里的状态还停在 running。若不处理，触发入口会一直以「有正在执行的评测」拒绝，
 * 这个数据集就再也无法评测。
 * <p>
 * 回收失败不能拖垮启动：触发评测前还有一层兜底回收，最坏情况也能自愈。
 *
 * @author lucky
 */
@Slf4j
@ConditionalOnAiEnabled
@Component
@RequiredArgsConstructor
public class EvalRunStartupRecovery implements ApplicationRunner {

    private final IAiEvalRunService runService;

    @Override
    public void run(ApplicationArguments args) {
        try {
            runService.recoverInterrupted();
        } catch (Exception e) {
            log.error("启动时回收评测批次失败，将在下次触发评测时重试", e);
        }
    }

}
