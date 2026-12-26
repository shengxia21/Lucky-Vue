package com.lucky.common.agent.execute;

import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.StringUtils;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * HTTP 工具出站请求校验
 * <p>
 * 工具调用参数由模型生成，若直接拼进 URL 发起请求，提示词注入可以放大为 SSRF：
 * 访问云元数据、内网管理口或本机服务。这里做四件事：
 * <ol>
 *     <li>协议只允许 http / https，拒绝 file、ftp、gopher 等非 HTTP 协议；</li>
 *     <li>域名必须命中配置的白名单（支持 {@code *.example.com} 通配子域），白名单为空时全部拒绝；</li>
 *     <li>解析域名的全部地址并拒绝回环、私网、链路本地、组播、保留地址，防止指向内网或本机；</li>
 *     <li>请求头名称与取值做合法性校验，拒绝 CR/LF 注入与非法请求头名。</li>
 * </ol>
 *
 * @author lucky
 */
public class HttpToolGuard {

    private static final Set<String> ALLOWED_SCHEMES = Set.of("http", "https");

    /**
     * RFC 7230 规定的请求头字段名合法字符
     */
    private static final Pattern HEADER_NAME = Pattern.compile("^[A-Za-z0-9!#$%&'*+.^_`|~-]+$");

    private final List<String> allowedHostPatterns;

    private final HostResolver hostResolver;

    public HttpToolGuard(List<String> allowedHosts) {
        this(allowedHosts, InetAddress::getAllByName);
    }

    HttpToolGuard(List<String> allowedHosts, HostResolver hostResolver) {
        this.allowedHostPatterns = allowedHosts == null ? List.of() : allowedHosts.stream()
            .filter(pattern -> StringUtils.isNotBlank(pattern))
            .map(pattern -> normalizeHost(pattern.trim()))
            .toList();
        this.hostResolver = hostResolver == null ? InetAddress::getAllByName : hostResolver;
    }

    /**
     * 校验最终请求地址（占位符替换之后）
     *
     * @param url 最终请求地址
     */
    public void validateUrl(String url) {
        if (StringUtils.isBlank(url)) {
            throw new ServiceException("工具调用地址不能为空");
        }
        URI uri;
        try {
            uri = URI.create(url.trim());
        } catch (Exception e) {
            throw new ServiceException("工具调用地址格式非法：" + url);
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!ALLOWED_SCHEMES.contains(scheme)) {
            throw new ServiceException("HTTP 工具仅支持 http/https 协议：" + scheme);
        }
        if (uri.getUserInfo() != null) {
            throw new ServiceException("HTTP 工具地址不允许携带用户信息");
        }
        String host = normalizeHost(uri.getHost());
        if (StringUtils.isBlank(host)) {
            throw new ServiceException("HTTP 工具地址缺少主机名");
        }
        if (allowedHostPatterns.isEmpty()) {
            throw new ServiceException("未配置 HTTP 工具域名白名单（lucky.ai.agent.http-allowed-hosts），已拒绝调用");
        }
        if (allowedHostPatterns.stream().noneMatch(pattern -> matchesHost(pattern, host))) {
            throw new ServiceException("HTTP 工具域名不在白名单中：" + host);
        }
        InetAddress[] addresses;
        try {
            addresses = hostResolver.resolve(host);
        } catch (UnknownHostException e) {
            throw new ServiceException("HTTP 工具域名无法解析：" + host);
        }
        if (addresses == null || addresses.length == 0) {
            throw new ServiceException("HTTP 工具域名无法解析：" + host);
        }
        for (InetAddress address : addresses) {
            if (isForbiddenAddress(address)) {
                throw new ServiceException("HTTP 工具地址不允许指向回环、私网或保留地址：" + host);
            }
        }
    }

    /**
     * 校验替换后的请求头，拒绝非法名称与 CR/LF 注入
     *
     * @param headers 最终请求头
     */
    public void validateHeaders(Map<String, String> headers) {
        if (headers == null || headers.isEmpty()) {
            return;
        }
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            String name = entry.getKey();
            if (name == null || !HEADER_NAME.matcher(name).matches()) {
                throw new ServiceException("HTTP 工具请求头名称非法：" + name);
            }
            String value = entry.getValue();
            if (value != null && (value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0 || value.indexOf('\0') >= 0)) {
                throw new ServiceException("HTTP 工具请求头值包含非法字符：" + name);
            }
        }
    }

    private boolean matchesHost(String pattern, String host) {
        if (pattern.startsWith("*.")) {
            String suffix = pattern.substring(1);
            return host.endsWith(suffix) && host.length() > suffix.length();
        }
        return pattern.equals(host);
    }

    private String normalizeHost(String host) {
        if (host == null) {
            return "";
        }
        String normalized = host.trim().toLowerCase(Locale.ROOT);
        if (normalized.startsWith("[") && normalized.endsWith("]")) {
            normalized = normalized.substring(1, normalized.length() - 1);
        }
        while (normalized.endsWith(".")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    /**
     * 判断地址是否属于回环、私网、链路本地、组播或保留地址
     */
    private boolean isForbiddenAddress(InetAddress address) {
        if (address == null) {
            return true;
        }
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
            || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = address.getAddress();
        if (address instanceof Inet4Address) {
            return isForbiddenIpv4(bytes, 0);
        }
        if (address instanceof Inet6Address) {
            int first = bytes[0] & 0xff;
            // fc00::/7 唯一本地地址
            if ((first & 0xfe) == 0xfc) {
                return true;
            }
            // IPv4 映射地址 ::ffff:a.b.c.d 按其 IPv4 地址判断
            boolean ipv4Mapped = true;
            for (int i = 0; i < 10; i++) {
                if (bytes[i] != 0) {
                    ipv4Mapped = false;
                    break;
                }
            }
            if (ipv4Mapped && (bytes[10] & 0xff) == 0xff && (bytes[11] & 0xff) == 0xff) {
                return isForbiddenIpv4(bytes, 12);
            }
        }
        return false;
    }

    private boolean isForbiddenIpv4(byte[] bytes, int offset) {
        int b0 = bytes[offset] & 0xff;
        int b1 = bytes[offset + 1] & 0xff;
        int b2 = bytes[offset + 2] & 0xff;
        if (b0 == 0) {
            // 0.0.0.0/8
            return true;
        }
        if (b0 == 100 && b1 >= 64 && b1 <= 127) {
            // 100.64.0.0/10 运营商级 NAT
            return true;
        }
        if (b0 == 192 && b1 == 0 && b2 == 0) {
            // 192.0.0.0/24 IETF 协议分配
            return true;
        }
        if (b0 == 192 && b1 == 0 && (b2 == 2 || b2 == 3)) {
            // 192.0.2.0/24 文档示例
            return true;
        }
        if (b0 == 198 && (b1 == 18 || b1 == 19)) {
            // 198.18.0.0/15 基准测试
            return true;
        }
        if (b0 == 198 && b1 == 51 && b2 == 100) {
            // 198.51.100.0/24 文档示例
            return true;
        }
        if (b0 == 203 && b1 == 0 && b2 == 113) {
            // 203.0.113.0/24 文档示例
            return true;
        }
        // 240.0.0.0/4 保留地址与 255.255.255.255 广播地址
        return b0 >= 240;
    }

    /**
     * 域名解析器，独立出来便于单测模拟 DNS 结果（如公网地址与 DNS 重绑定场景）
     */
    @FunctionalInterface
    interface HostResolver {

        InetAddress[] resolve(String host) throws UnknownHostException;

    }

}
