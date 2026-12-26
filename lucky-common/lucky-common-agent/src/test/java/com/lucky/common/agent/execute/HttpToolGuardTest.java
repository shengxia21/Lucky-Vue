package com.lucky.common.agent.execute;

import com.lucky.common.core.exception.ServiceException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * HTTP 工具出站校验
 * <p>
 * 锁住四类 SSRF 防线：非 HTTP 协议、域名白名单、回环/私网/保留地址拦截（含 DNS 重绑定复查）、
 * 请求头 CR/LF 注入。
 *
 * @author lucky
 */
class HttpToolGuardTest {

    private static final String ALLOWED_HOST = "api.example.com";

    @Test
    @DisplayName("回环地址：即使域名命中白名单也拒绝")
    void rejectsLoopbackAddress() {
        HttpToolGuard guard = guard(List.of("127.0.0.1", "localhost"), resolving("127.0.0.1"));

        assertThatThrownBy(() -> guard.validateUrl("http://127.0.0.1:8080/actuator"))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("回环、私网或保留地址");
        assertThatThrownBy(() -> guard.validateUrl("http://localhost:8080/"))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("回环、私网或保留地址");
    }

    @Test
    @DisplayName("私网、链路本地与保留地址：白名单域名解析到这些地址时拒绝")
    void rejectsPrivateAndReservedAddresses() {
        for (String ip : List.of("10.0.0.5", "172.16.1.2", "192.168.1.10", "169.254.169.254",
            "100.64.0.1", "0.0.0.0", "224.0.0.1", "255.255.255.255", "::1", "fc00::1", "fe80::1")) {
            HttpToolGuard guard = guard(List.of(ALLOWED_HOST), resolving(ip));

            assertThatThrownBy(() -> guard.validateUrl("https://" + ALLOWED_HOST + "/api"), ip)
                .isInstanceOf(ServiceException.class)
                .hasMessageContaining("回环、私网或保留地址");
        }
    }

    @Test
    @DisplayName("DNS 返回多个地址时只要有一个是内网地址就拒绝")
    void rejectsWhenAnyResolvedAddressIsForbidden() {
        HttpToolGuard guard = guard(List.of(ALLOWED_HOST), resolving("93.184.216.34", "192.168.1.10"));

        assertThatThrownBy(() -> guard.validateUrl("https://" + ALLOWED_HOST + "/api"))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("回环、私网或保留地址");
    }

    @Test
    @DisplayName("DNS 重绑定：每次调用都重新解析校验，第二次解析到内网地址时拒绝")
    void revalidatesOnEveryCallToMitigateDnsRebinding() {
        AtomicInteger calls = new AtomicInteger();
        HttpToolGuard.HostResolver rebinding = host -> {
            String ip = calls.getAndIncrement() == 0 ? "93.184.216.34" : "127.0.0.1";
            return new InetAddress[]{InetAddress.getByName(ip)};
        };
        HttpToolGuard guard = new HttpToolGuard(List.of(ALLOWED_HOST), rebinding);

        assertThatCode(() -> guard.validateUrl("https://" + ALLOWED_HOST + "/api")).doesNotThrowAnyException();
        assertThatThrownBy(() -> guard.validateUrl("https://" + ALLOWED_HOST + "/api"))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("回环、私网或保留地址");
    }

    @Test
    @DisplayName("协议限制：只允许 http/https，拒绝 file/ftp/gopher 等协议")
    void rejectsNonHttpSchemes() {
        HttpToolGuard guard = guard(List.of(ALLOWED_HOST), resolving("93.184.216.34"));

        for (String url : List.of("file:///etc/passwd", "ftp://" + ALLOWED_HOST + "/a",
            "gopher://" + ALLOWED_HOST + "/_GET", "//" + ALLOWED_HOST + "/a")) {
            assertThatThrownBy(() -> guard.validateUrl(url), url)
                .isInstanceOf(ServiceException.class)
                .hasMessageContaining("仅支持 http/https 协议");
        }
    }

    @Test
    @DisplayName("域名白名单：不在白名单的域名拒绝，白名单为空时全部拒绝")
    void enforcesHostAllowlist() {
        HttpToolGuard guard = guard(List.of(ALLOWED_HOST), resolving("93.184.216.34"));
        assertThatThrownBy(() -> guard.validateUrl("https://evil.example.org/api"))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("域名不在白名单中");

        HttpToolGuard empty = guard(List.of(), resolving("93.184.216.34"));
        assertThatThrownBy(() -> empty.validateUrl("https://" + ALLOWED_HOST + "/api"))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("未配置 HTTP 工具域名白名单");
    }

    @Test
    @DisplayName("域名白名单：支持 *.example.com 通配子域，匹配忽略大小写与末尾点")
    void supportsWildcardAndNormalizesHost() {
        HttpToolGuard guard = guard(List.of(" *.example.com "), resolving("93.184.216.34"));

        assertThatCode(() -> guard.validateUrl("https://api.example.com/v1")).doesNotThrowAnyException();
        assertThatCode(() -> guard.validateUrl("HTTPS://SUB.API.EXAMPLE.COM./v1")).doesNotThrowAnyException();
        assertThatThrownBy(() -> guard.validateUrl("https://example.com/v1"))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("域名不在白名单中");
        assertThatThrownBy(() -> guard.validateUrl("https://notexample.com/v1"))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("域名不在白名单中");
    }

    @Test
    @DisplayName("公网地址放行；携带用户信息、缺少主机名或格式非法的地址拒绝")
    void allowsPublicAddressAndRejectsAbnormalUrls() {
        HttpToolGuard guard = guard(List.of(ALLOWED_HOST), resolving("93.184.216.34"));

        assertThatCode(() -> guard.validateUrl("https://" + ALLOWED_HOST + "/api/orders?id=1"))
            .doesNotThrowAnyException();
        assertThatThrownBy(() -> guard.validateUrl("https://user@api.example.com/api"))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("用户信息");
        assertThatThrownBy(() -> guard.validateUrl("not a url"))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("格式非法");
    }

    @Test
    @DisplayName("请求头校验：非法名称与 CR/LF 注入被拒绝，正常请求头放行")
    void validatesHeaders() {
        HttpToolGuard guard = guard(List.of(ALLOWED_HOST), resolving("93.184.216.34"));

        assertThatCode(() -> guard.validateHeaders(Map.of("Authorization", "Bearer token", "X-Trace-Id", "abc")))
            .doesNotThrowAnyException();
        assertThatThrownBy(() -> guard.validateHeaders(Map.of("X-Test", "ok\r\nX-Injected: 1")))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("请求头值包含非法字符");
        assertThatThrownBy(() -> guard.validateHeaders(Map.of("Bad Header", "value")))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("请求头名称非法");
    }

    private static HttpToolGuard guard(List<String> allowedHosts, HttpToolGuard.HostResolver resolver) {
        return new HttpToolGuard(allowedHosts, resolver);
    }

    private static HttpToolGuard.HostResolver resolving(String... ips) {
        return host -> {
            InetAddress[] addresses = new InetAddress[ips.length];
            for (int i = 0; i < ips.length; i++) {
                addresses[i] = InetAddress.getByName(ips[i]);
            }
            return addresses;
        };
    }

}
