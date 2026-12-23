package com.gb28181.server.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 声明式接口权限控制注解（由 AuthAndAuditInterceptor 在进入 Controller 前强制校验，不通过直接返回 HTTP 403 并写入 SM3 审计日志）。
 * <p>
 * 标准权限码：
 * <ul>
 *     <li>video:live - 实时预览</li>
 *     <li>video:playback - 录像检索与回放</li>
 *     <li>video:ptz - 云台与语音广播控制</li>
 *     <li>video:download - 录像/报表导出下载</li>
 *     <li>device:manage - 设备/SDK/编排目录/级联/流媒体节点运维</li>
 *     <li>security:manage - 三员分立：租户/用户/角色/权限管理（仅 SEC_ADMIN / ADMIN）</li>
 *     <li>audit:view - 三员分立：安全审计日志独立查看（仅 AUDITOR / ADMIN）</li>
 *     <li>system:config - 持久化配置中心管理</li>
 *     <li>license:manage - 商业 License 离线文件导入</li>
 *     <li>openapi:manage - 开放平台第三方应用凭证管理</li>
 * </ul>
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequirePermission {

    String value() default "";

    String[] roles() default {};
}
