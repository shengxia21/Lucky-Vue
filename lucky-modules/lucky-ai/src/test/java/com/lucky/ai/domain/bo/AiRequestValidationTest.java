package com.lucky.ai.domain.bo;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 对话、智能体与 RAG 入口参数上限
 * <p>
 * 超长输入会放大 Token 消耗与超时风险，入口必须在进入业务前用校验注解拦下并给出明确提示。
 *
 * @author lucky
 */
class AiRequestValidationTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    @DisplayName("通用对话：消息条数超过上限时校验失败并提示条数上限")
    void rejectsTooManyChatMessages() {
        AiChatBo request = new AiChatBo();
        List<AiChatMessageBo> messages = new ArrayList<>();
        for (int i = 0; i <= AiChatBo.MAX_MESSAGES; i++) {
            messages.add(message("user", "你好"));
        }
        request.setMessages(messages);

        String message = firstMessage(validator.validate(request));

        assertThat(message).contains("消息条数不能超过" + AiChatBo.MAX_MESSAGES + "条");
    }

    @Test
    @DisplayName("通用对话：单条消息超过字符上限时校验失败")
    void rejectsOverlongChatMessage() {
        AiChatBo request = new AiChatBo();
        request.setMessages(List.of(message("user", "a".repeat(AiChatMessageBo.MAX_CONTENT_LENGTH + 1))));

        String message = firstMessage(validator.validate(request));

        assertThat(message).contains("单条消息不能超过" + AiChatMessageBo.MAX_CONTENT_LENGTH + "个字符");
    }

    @Test
    @DisplayName("通用对话：处于边界值（条数与单条长度均为上限）时校验通过")
    void acceptsChatRequestAtBoundary() {
        AiChatBo request = new AiChatBo();
        List<AiChatMessageBo> messages = new ArrayList<>();
        for (int i = 0; i < AiChatBo.MAX_MESSAGES; i++) {
            messages.add(message("user", "a".repeat(AiChatMessageBo.MAX_CONTENT_LENGTH)));
        }
        request.setMessages(messages);

        assertThat(validator.validate(request)).isEmpty();
    }

    @Test
    @DisplayName("智能体对话：单轮输入超过长度上限时校验失败")
    void rejectsOverlongAgentMessage() {
        AgentChatBo request = new AgentChatBo();
        request.setAgentId(1L);
        request.setMessage("问".repeat(AgentChatBo.MAX_MESSAGE_LENGTH + 1));

        String message = firstMessage(validator.validate(request));

        assertThat(message).contains("输入内容不能超过" + AgentChatBo.MAX_MESSAGE_LENGTH + "个字符");
    }

    @Test
    @DisplayName("RAG 问答：问题超过长度上限时校验失败")
    void rejectsOverlongRagQuestion() {
        RagAskBo request = new RagAskBo();
        request.setQuestion("问".repeat(RagAskBo.MAX_QUESTION_LENGTH + 1));

        String message = firstMessage(validator.validate(request));

        assertThat(message).contains("问题不能超过" + RagAskBo.MAX_QUESTION_LENGTH + "个字符");
    }

    private static AiChatMessageBo message(String role, String content) {
        AiChatMessageBo message = new AiChatMessageBo();
        message.setRole(role);
        message.setContent(content);
        return message;
    }

    private static <T> String firstMessage(Set<ConstraintViolation<T>> violations) {
        assertThat(violations).isNotEmpty();
        return violations.iterator().next().getMessage();
    }

}
