package com.textbook.loop.common;

import com.textbook.loop.config.AppProps;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URI;
import java.util.Arrays;
import java.util.List;

/**
 * CORS 过滤器：同源请求一律放行，跨域只认白名单。
 *
 * <p>为什么需要它：生产环境前端与后端同源（Nginx 反代 {@code /api/} 到后端），
 * 但浏览器对 <b>POST / PUT / DELETE</b> 即使在同源情况下也会带 {@code Origin} 头。
 * Spring MVC 的 {@code addCorsMappings} 是静态映射：只要注册了映射，任何带 Origin 的请求
 * 都会被拿去和列表比对，不在列表里就直接 {@code 403 Invalid CORS request} ——
 * 于是"同源部署、浏览器里发验证码报网络异常、curl 却一切正常"这种坑就出现了
 * （2026-11-30 线上 HTTPS 域名上线后真实踩到）。</p>
 *
 * <p>因此这里按请求动态判断：{@code Origin} 的 host 与本次请求的 Host 相同 → 视为同源放行；
 * 否则必须命中 {@code app.cors-allowed-origins}（本地开发端口白名单）。
 * 白名单外的跨域请求直接 403，不进入业务逻辑。</p>
 */
@Component
@Order(Integer.MIN_VALUE + 100)
public class SameOriginCorsFilter extends OncePerRequestFilter {

    /**
     * 与 {@code org.springframework.core.Ordered} 无关的一个很小值：
     * 只要排在鉴权、分页等业务过滤器之前即可。用常量避免额外 import。
     */
    private static final int HIGHEST_PRECEDENCE_FILTER = Integer.MIN_VALUE + 100;

    private static final List<String> ALLOW_METHODS =
            List.of("GET", "POST", "PUT", "DELETE", "OPTIONS");

    private final List<String> allowedOrigins;

    public SameOriginCorsFilter(AppProps props) {
        String raw = props.getCorsAllowedOrigins();
        this.allowedOrigins = raw == null || raw.isBlank()
                ? List.of()
                : Arrays.stream(raw.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String origin = request.getHeader(HttpHeaders.ORIGIN);
        if (origin == null || origin.isBlank()) {
            // 非浏览器请求（curl / 服务端调用）或同源 GET：不需要任何 CORS 头
            chain.doFilter(request, response);
            return;
        }

        if (!isSameOrigin(origin, request) && !allowedOrigins.contains(origin)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setCharacterEncoding("UTF-8");
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write("{\"code\":40300,\"message\":\"跨域来源不被允许：" + origin + "\"}");
            return;
        }

        response.setHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, origin);
        response.setHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true");
        response.setHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS, String.join(",", ALLOW_METHODS));
        String requestedHeaders = request.getHeader(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS);
        response.setHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS,
                requestedHeaders != null && !requestedHeaders.isBlank() ? requestedHeaders : "*");
        response.setHeader(HttpHeaders.ACCESS_CONTROL_MAX_AGE, "3600");
        response.setHeader("Vary", HttpHeaders.ORIGIN);

        // 预检请求到此为止，不再往业务链路走
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())
                && request.getHeader(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD) != null) {
            response.setStatus(HttpServletResponse.SC_OK);
            return;
        }
        chain.doFilter(request, response);
    }

    /** Origin 的 host 与本次请求的 Host（Nginx 用 proxy_set_header Host $host 透传）一致即同源。 */
    private static boolean isSameOrigin(String origin, HttpServletRequest request) {
        try {
            String host = URI.create(origin).getHost();
            String serverName = request.getServerName();
            return host != null && serverName != null && host.equalsIgnoreCase(serverName);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
