package com.lucky.common.ai.factory;

import com.lucky.common.ai.llm.image.provider.ImageProvider;
import org.springframework.beans.BeansException;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 图片提供商工厂
 *
 * @author lucky
 */
public class ImageProviderFactory implements ApplicationContextAware {

    private final Map<String, ImageProvider> imageProviderMap = new ConcurrentHashMap<>();

    @Override
    public void setApplicationContext(ApplicationContext applicationContext) throws BeansException {
        // 初始化时收集所有ImageProvider的实现
        Map<String, ImageProvider> providerMap = applicationContext.getBeansOfType(ImageProvider.class);
        for (ImageProvider provider : providerMap.values()) {
            if (provider != null ) {
                imageProviderMap.put(provider.getProviderName(), provider);
            }
        }
    }

    /**
     * 根据名称获取图片提供商实现（不存在则抛出异常）
     *
     * @param provider 提供商名称
     * @return 图片提供商实现
     */
    public ImageProvider getOriginalProvider(String provider) {
        ImageProvider providerInstance = imageProviderMap.get(provider);
        if (providerInstance == null) {
            throw new IllegalArgumentException("暂不支持 " + provider + " 提供商的图片服务功能");
        }
        return providerInstance;
    }

}
