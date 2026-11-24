package com.geekyan.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.configuration.WebSecurityCustomizer;

@Configuration
public class GeekyanSecurityConfig {

    /**
     * 配置 Geekyan 相关的 Web 安全自定义器
     */
    @Bean
    public WebSecurityCustomizer geekyanWebSecurityCustomizer() {
        return web -> web.ignoring()
                .antMatchers("/geekyan/account/visitor-login")
                .antMatchers("/geekyan/account/login")
                .antMatchers("/geekyan/account/register");
    }
}
