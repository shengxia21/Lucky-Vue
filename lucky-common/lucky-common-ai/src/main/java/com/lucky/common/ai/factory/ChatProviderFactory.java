package com.lucky.common.ai.factory;

import com.lucky.common.ai.llm.chat.provider.ChatProvider;
import org.springframework.beans.BeansException;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 聊天提供商工厂
 *
 * @author lucky
 */
public class ChatProviderFactory implements ApplicationContextAware {

    private final Map<String, ChatProvider> chatProviderMap = new ConcurrentHashMap<>();

    @Override
    public void setApplicationContext(ApplicationContext applicationContext) throws BeansException {
        // 初始化时收集所有ChatProvider的实现
        Map<String, ChatProvider> providerMap = applicationContext.getBeansOfType(ChatProvider.class);
        for (ChatProvider provider : providerMap.values()) {
            if (provider != null) {
                chatProviderMap.put(provider.getProviderName(), provider);
            }
        }
    }

    /**
     * 根据名称获取聊天提供商实现（不存在则抛出异常）
     *
     * @param provider 提供商名称
     * @return 聊天提供商实现
     */
    public ChatProvider getOriginalProvider(String provider) {
        ChatProvider providerInstance = chatProviderMap.get(provider);
        if (providerInstance == null) {
            throw new IllegalArgumentException("暂不支持 " + provider + " 提供商的聊天服务");
        }
        return providerInstance;
    }

}