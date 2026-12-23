package com.gb28181.common.context;

/**
 * 线程级多租户上下文（供 MyBatis-Plus TenantLineInnerInterceptor 自动拼接 SQL tenant_id 条件）。
 * <ul>
 *     <li>tenantId == null 或 ignore == true：全局模式（用于 SIP 底层收包线程、ZLM Hook、定时任务、超管全局视角）</li>
 *     <li>tenantId != null 且 ignore == false：严格租户隔离模式（自动注入 WHERE tenant_id = ? 及 INSERT tenant_id）</li>
 * </ul>
 */
public final class TenantContextHolder {

    private static final ThreadLocal<Long> TENANT_ID = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> IGNORE_TENANT = new ThreadLocal<>();

    private TenantContextHolder() {
    }

    public static void setTenantId(Long tenantId) {
        TENANT_ID.set(tenantId);
        IGNORE_TENANT.set(false);
    }

    public static Long getTenantId() {
        return TENANT_ID.get();
    }

    public static void setIgnore(boolean ignore) {
        IGNORE_TENANT.set(ignore);
    }

    public static boolean isIgnored() {
        Boolean flag = IGNORE_TENANT.get();
        return Boolean.TRUE.equals(flag) || TENANT_ID.get() == null;
    }

    public static void clear() {
        TENANT_ID.remove();
        IGNORE_TENANT.remove();
    }
}
