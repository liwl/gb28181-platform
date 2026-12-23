-- =============================================================================
-- v3.0 架构级升级脚本 (MySQL 8.0)
-- 升级内容：
--   1. 为尚未具备 tenant_id 的全部核心业务表补齐 tenant_id（支持 MyBatis-Plus SQL 级强制隔离）
--   2. 新增持久化分组配置中心表 sys_config（5大配置域落库+热生效）
--   3. sys_license 去除客户端传入公钥风险（保留记录字段，实际验签强制使用服务端内置固化公钥）
-- =============================================================================

USE gb28181_platform;

-- 1. 补齐全部核心业务表的 tenant_id 字段与索引，消除多租户隔离盲区
ALTER TABLE gb_device_channel
    ADD COLUMN tenant_id BIGINT NOT NULL DEFAULT 1 COMMENT '租户ID' AFTER id,
    ADD INDEX idx_gb_ch_tenant (tenant_id, device_id);

ALTER TABLE gb_sdk_device
    ADD COLUMN tenant_id BIGINT NOT NULL DEFAULT 1 COMMENT '租户ID' AFTER id,
    ADD INDEX idx_gb_sdk_tenant (tenant_id, vendor_code);

ALTER TABLE gb_catalog_group
    ADD COLUMN tenant_id BIGINT NOT NULL DEFAULT 1 COMMENT '租户ID' AFTER id,
    ADD INDEX idx_gb_cat_grp_tenant (tenant_id, parent_id);

ALTER TABLE gb_catalog_channel_rel
    ADD COLUMN tenant_id BIGINT NOT NULL DEFAULT 1 COMMENT '租户ID' AFTER id,
    ADD INDEX idx_gb_cat_rel_tenant (tenant_id, group_id);

ALTER TABLE gb_parent_platform
    ADD COLUMN tenant_id BIGINT NOT NULL DEFAULT 1 COMMENT '租户ID' AFTER id,
    ADD INDEX idx_gb_parent_tenant (tenant_id);

ALTER TABLE gb_alarm_record
    ADD COLUMN tenant_id BIGINT NOT NULL DEFAULT 1 COMMENT '租户ID' AFTER id,
    ADD INDEX idx_gb_alarm_tenant (tenant_id, alarm_time);

ALTER TABLE sys_audit_log
    ADD COLUMN tenant_id BIGINT NOT NULL DEFAULT 1 COMMENT '租户ID' AFTER id,
    ADD INDEX idx_sys_audit_tenant (tenant_id, create_time);

-- 2. 持久化分组配置中心表（按 5 大配置域细粒度拆分管理）
CREATE TABLE IF NOT EXISTS sys_config (
    id           BIGINT       NOT NULL COMMENT '雪花主键',
    config_group VARCHAR(32)  NOT NULL COMMENT '配置域: SIP_SIGNALING/MEDIA_STREAM/STORAGE_RECORD/SECURITY_AUTH/ALERT_NOTIFY',
    config_key   VARCHAR(64)  NOT NULL COMMENT '配置项键名',
    config_value VARCHAR(512) NULL     COMMENT '配置项值',
    value_type   VARCHAR(16)  NOT NULL DEFAULT 'STRING' COMMENT 'STRING/INT/BOOLEAN/SECRET',
    label        VARCHAR(128) NOT NULL COMMENT '中文展示名称',
    description  VARCHAR(255) NULL     COMMENT '配置说明',
    restart_req  SMALLINT     NOT NULL DEFAULT 0 COMMENT '0热生效/1需重启生效',
    sort_order   INT          NOT NULL DEFAULT 0 COMMENT '排序号',
    updated_by   VARCHAR(64)  NULL     COMMENT '最后修改人',
    update_time  TIMESTAMP    NOT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_config_key (config_group, config_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系统分组配置中心表';
