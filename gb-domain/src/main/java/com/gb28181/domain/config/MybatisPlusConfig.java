package com.gb28181.domain.config;

import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.gb28181.common.context.TenantContextHolder;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Set;

/**
 * 企业级 MyBatis-Plus 插件链：
 * 1. TenantLineInnerInterceptor（必须在分页插件之前）：对全部租户隔离业务表自动注入 tenant_id 条件，杜绝跨租户越权读写；
 * 2. OptimisticLockerInnerInterceptor：乐观锁防并发覆盖；
 * 3. PaginationInnerInterceptor：自动适配 MySQL / 达梦 DM8 / 人大金仓 KingbaseES / openGauss 分页方言。
 */
@Configuration
@MapperScan("com.gb28181.domain.mapper")
public class MybatisPlusConfig {

    private static final Set<String> TENANT_ISOLATED_TABLES = Set.of(
            "gb_device",
            "gb_device_channel",
            "gb_sdk_device",
            "gb_catalog_group",
            "gb_catalog_channel_rel",
            "gb_parent_platform",
            "gb_alarm_record",
            "gb_alarm_rule",
            "gb_record_plan",
            "gb_cloud_record",
            "gb_vqd_task_log",
            "gb_tv_wall",
            "gb_tv_wall_scene",
            "gb_decoder_device",
            "gb_preview_preset",
            "gb_map_layer",
            "gb_map_marker",
            "gb_mobile_position",
            "sys_user",
            "sys_role",
            "sys_open_app",
            "sys_audit_log"
    );

    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();

        interceptor.addInnerInterceptor(new TenantLineInnerInterceptor(new TenantLineHandler() {
            @Override
            public Expression getTenantId() {
                Long tid = TenantContextHolder.getTenantId();
                return new LongValue(tid != null ? tid : 1L);
            }

            @Override
            public String getTenantIdColumn() {
                return "tenant_id";
            }

            @Override
            public boolean ignoreTable(String tableName) {
                if (TenantContextHolder.isIgnored()) {
                    return true;
                }
                if (tableName == null) {
                    return true;
                }
                String normalized = tableName.replace("`", "").replace("\"", "").toLowerCase();
                return !TENANT_ISOLATED_TABLES.contains(normalized);
            }
        }));

        interceptor.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
        interceptor.addInnerInterceptor(new PaginationInnerInterceptor());
        return interceptor;
    }
}
