package com.lucky.ai.domain.vo;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 密钥视图对象的序列化约束
 * <p>
 * 明文密钥只用于服务端脱敏计算，即使某条返回路径忘记手动清空，也不能被序列化给前端。
 *
 * @author lucky
 */
class AiApiKeyVoTest {

    @Test
    @DisplayName("序列化时不输出密钥明文，只保留脱敏值")
    void serializationNeverExposesPlainKey() throws Exception {
        AiApiKeyVo vo = new AiApiKeyVo();
        vo.setKeyId(1L);
        vo.setApiKey("sk-secret-plaintext");
        vo.setMaskedKey("sk-****text");

        String json = new ObjectMapper().writeValueAsString(vo);

        assertThat(json).doesNotContain("sk-secret-plaintext");
        assertThat(json).doesNotContain("apiKey");
        assertThat(json).contains("sk-****text");
    }

}
