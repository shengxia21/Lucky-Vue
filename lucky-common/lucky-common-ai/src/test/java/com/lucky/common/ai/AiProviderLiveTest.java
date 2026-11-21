package com.lucky.common.ai;

import com.lucky.common.ai.config.AiProperties;
import com.lucky.common.ai.factory.ChatModelFactory;
import com.lucky.common.ai.gateway.AiGateway;
import com.lucky.common.ai.model.AiCallContext;
import com.lucky.common.ai.model.AiUsage;
import com.lucky.common.ai.model.ChatResult;
import com.lucky.common.ai.model.ModelConfig;
import dev.langchain4j.data.message.UserMessage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 三家厂商真实调用冒烟测试
 * <p>
 * 校验 {@code ai_model} 初始化脚本中的模型标识在厂商侧确实可用，同时验证
 * {@link ChatModelFactory} 构建实例、{@link AiGateway} 发起调用与用量采集的完整链路。
 * <p>
 * 默认不执行，避免本地/CI 构建产生真实费用与网络依赖。需要显式开启：
 * <pre>
 * mvn -pl lucky-common/lucky-common-ai -Dtest=AiProviderLiveTest -Dlucky.ai.live=true test
 * </pre>
 * 密钥从环境变量读取，缺失时对应用例自动跳过：
 * <ul>
 *     <li>DEEPSEEK_API_KEY</li>
 *     <li>DASHSCOPE_API_KEY（通义千问 / 阿里云百炼）</li>
 *     <li>ZHIPUAI_API_KEY（智谱）</li>
 * </ul>
 *
 * @author lucky
 */
@EnabledIfSystemProperty(named = "lucky.ai.live", matches = "true")
class AiProviderLiveTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(90);

    private final AiProperties properties = new AiProperties();

    private final ChatModelFactory factory = new ChatModelFactory(properties);

    private final List<AiUsage> usages = new ArrayList<>();

    private final AiGateway gateway = new AiGateway(factory, List.of(usages::add), List.of());

    @Test
    @Timeout(120)
    @DisplayName("DeepSeek：deepseek-flash 应返回有效回答")
    void deepseekShouldRespond() {
        assertProvider("deepseek", "https://api.deepseek.com/v1", "DEEPSEEK_API_KEY", "deepseek-flash");
    }

    @Test
    @Timeout(120)
    @DisplayName("通义千问：qwen3.8-flash 应返回有效回答")
    void qwenShouldRespond() {
        assertProvider("qwen", "https://dashscope.aliyuncs.com/compatible-mode/v1", "DASHSCOPE_API_KEY", "qwen3.8-flash");
    }

    @Test
    @Timeout(120)
    @DisplayName("智谱：glm-5.3 应返回有效回答")
    void zhipuShouldRespond() {
        assertProvider("zhipu", "https://open.bigmodel.cn/api/paas/v4", "ZHIPUAI_API_KEY", "glm-5.3");
    }

    @Test
    @Timeout(120)
    @DisplayName("DeepSeek：流式调用应分片返回并正常结束")
    void deepseekStreamingShouldRespond() throws InterruptedException {
        String apiKey = System.getenv("DEEPSEEK_API_KEY");
        assumeTrue(apiKey != null && !apiKey.isBlank(), "未配置 DEEPSEEK_API_KEY，跳过流式调用");

        ModelConfig config = config("deepseek", "https://api.deepseek.com/v1", apiKey, "deepseek-flash");
        StringBuilder content = new StringBuilder();
        AtomicReference<Throwable> error = new AtomicReference<>();
        CountDownLatch done = new CountDownLatch(1);

        gateway.stream(List.of(config), List.of(UserMessage.from("只回复两个字：可用")),
            AiCallContext.of("live-stream", "test"),
            content::append,
            done::countDown,
            e -> {
                error.set(e);
                done.countDown();
            });

        assertThat(done.await(90, TimeUnit.SECONDS)).as("流式响应超时").isTrue();
        assertThat(error.get()).as("流式调用异常").isNull();
        assertThat(content.toString()).isNotBlank();
    }

    private void assertProvider(String providerCode, String baseUrl, String envName, String modelKey) {
        String apiKey = System.getenv(envName);
        assumeTrue(apiKey != null && !apiKey.isBlank(), "未配置 " + envName + "，跳过 " + providerCode);

        ChatResult result = gateway.chat(
            List.of(config(providerCode, baseUrl, apiKey, modelKey)),
            List.of(UserMessage.from("只回复两个字：可用")),
            AiCallContext.of("live-" + providerCode, "test")
        );

        assertThat(result.text()).as(providerCode + " 回复内容").isNotBlank();
        assertThat(usages).as(providerCode + " 用量应被采集").isNotEmpty();
        AiUsage last = usages.get(usages.size() - 1);
        assertThat(last.success()).isTrue();
        assertThat(last.modelKey()).isEqualTo(modelKey);
        assertThat(last.totalTokens()).isPositive();
    }

    private ModelConfig config(String providerCode, String baseUrl, String apiKey, String modelKey) {
        return new ModelConfig(1L, 1L, providerCode, baseUrl, apiKey, modelKey,
            0.3, 2048, TIMEOUT, false);
    }

}
