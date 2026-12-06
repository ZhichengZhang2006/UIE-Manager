package com.uie.manager.web;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 前端是纯静态单页：index.html 直接由 Spring 的静态资源处理器提供。
 * 这里不再做 forward 映射，避免与 static-path-pattern=/** 冲突。
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {
}
