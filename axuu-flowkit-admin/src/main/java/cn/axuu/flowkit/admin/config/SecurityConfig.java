package cn.axuu.flowkit.admin.config;

import cn.axuu.flowkit.admin.security.JwtAuthFilter;
import cn.axuu.flowkit.admin.security.LocalUserDirectorySpi;
import cn.axuu.flowkit.admin.security.UserDirectorySpi;
import cn.axuu.flowkit.admin.system.mapper.SysUserMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * 无状态 JWT 安全链（Q5/Q11-A）。login、ping、OpenAPI 文档放行；其余必须登录。
 * 引擎 REST 不在本应用管辖内（内网信任边界，见 ADR-0016）。
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    @ConditionalOnMissingBean(UserDirectorySpi.class)
    public UserDirectorySpi defaultUserDirectorySpi(SysUserMapper userMapper) {
        return new LocalUserDirectorySpi(userMapper);
    }

    @Bean
    public SecurityFilterChain chain(HttpSecurity http, JwtAuthFilter jwtFilter) throws Exception {
        return http
                .csrf(csrf -> csrf.disable())
                .formLogin(f -> f.disable())
                .httpBasic(b -> b.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/api/admin/auth/login", "/api/admin/auth/public-key", "/api/admin/auth/sso/config", "/api/admin/ping", "/error", "/api/admin/hooks/**",
                                "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        .requestMatchers("/api/admin/**").authenticated()
                        .anyRequest().permitAll()) // M21 一体化：静态资源与 SPA 深链放行（业务全在 /api/admin，鉴权不受影响）
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }
}