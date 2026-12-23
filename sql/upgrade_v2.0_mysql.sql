-- =============================================================================
-- v2.0 企业级商用架构增量升级脚本 (MySQL 8.0)
-- 升级内容：
--   1. 核心表补齐多租户 (tenant_id)、逻辑删除 (deleted)、乐观锁 (version)
--   2. 新增企业级多租户、三员分立角色及通道组数据权限表
--   3. 新增云端录像计划表与 MP4 切片索引表
--   4. 新增视频质量诊断 (VQD) 巡检日志表
--   5. 新增开放平台 OpenAPI 应用凭证表与国密 SM2 商业 License 授权表
-- =============================================================================

USE gb28181_platform;

-- 1. 存量核心表补齐企业级字段
ALTER TABLE gb_device
    ADD COLUMN tenant_id BIGINT NOT NULL DEFAULT 1 COMMENT '租户ID' AFTER id,
    ADD COLUMN deleted SMALLINT NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0正常/1已删' AFTER keepalive_time,
    ADD COLUMN version INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号' AFTER deleted,
    ADD INDEX idx_gb_device_tenant (tenant_id, online_status);

ALTER TABLE sys_user
    ADD COLUMN tenant_id BIGINT NOT NULL DEFAULT 1 COMMENT '所属租户ID' AFTER id,
    ADD INDEX idx_sys_user_tenant (tenant_id);

-- 2. 企业级多租户表
CREATE TABLE IF NOT EXISTS sys_tenant (
    id            BIGINT       NOT NULL COMMENT '雪花主键',
    tenant_code   VARCHAR(64)  NOT NULL COMMENT '租户编码',
    tenant_name   VARCHAR(128) NOT NULL COMMENT '租户/机构名称',
    contact_name  VARCHAR(64)  NULL     COMMENT '联系人',
    contact_phone VARCHAR(32)  NULL     COMMENT '联系电话',
    max_devices   INT          NOT NULL DEFAULT 500  COMMENT '最大接入设备配额',
    max_streams   INT          NOT NULL DEFAULT 100  COMMENT '最大并发流配额',
    expire_time   TIMESTAMP    NULL     COMMENT '租户到期时间',
    enabled       SMALLINT     NOT NULL DEFAULT 1    COMMENT '0停用/1启用',
    deleted       SMALLINT     NOT NULL DEFAULT 0    COMMENT '逻辑删除',
    version       INT          NOT NULL DEFAULT 0    COMMENT '乐观锁',
    created_by    VARCHAR(64)  NULL     COMMENT '创建人',
    updated_by    VARCHAR(64)  NULL     COMMENT '更新人',
    create_time   TIMESTAMP    NOT NULL COMMENT '创建时间',
    update_time   TIMESTAMP    NOT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_tenant_code (tenant_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='企业多租户表';

-- 3. 角色与三员分立精细权限表
CREATE TABLE IF NOT EXISTS sys_role (
    id                BIGINT       NOT NULL COMMENT '雪花主键',
    tenant_id         BIGINT       NOT NULL DEFAULT 1 COMMENT '租户ID',
    role_code         VARCHAR(32)  NOT NULL COMMENT '角色编码: SYS_ADMIN/SEC_ADMIN/AUDITOR/OPERATOR',
    role_name         VARCHAR(64)  NOT NULL COMMENT '角色名称',
    data_scope        VARCHAR(32)  NOT NULL DEFAULT 'ALL' COMMENT 'ALL/CUSTOM_GROUPS',
    can_live          SMALLINT     NOT NULL DEFAULT 1 COMMENT '实时预览权限',
    can_playback      SMALLINT     NOT NULL DEFAULT 1 COMMENT '录像回放权限',
    can_ptz           SMALLINT     NOT NULL DEFAULT 1 COMMENT '云台控制权限',
    can_download      SMALLINT     NOT NULL DEFAULT 1 COMMENT '录像下载权限',
    can_manage_device SMALLINT     NOT NULL DEFAULT 0 COMMENT '设备配置管理权限',
    can_view_audit    SMALLINT     NOT NULL DEFAULT 0 COMMENT '安全审计查看权限',
    remark            VARCHAR(255) NULL     COMMENT '备注',
    deleted           SMALLINT     NOT NULL DEFAULT 0 COMMENT '逻辑删除',
    create_time       TIMESTAMP    NOT NULL COMMENT '创建时间',
    update_time       TIMESTAMP    NOT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_role_tenant_code (tenant_id, role_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='角色与三员分立权限表';

-- 4. 角色与编排目录数据权限绑定表
CREATE TABLE IF NOT EXISTS sys_role_catalog_rel (
    id          BIGINT    NOT NULL COMMENT '雪花主键',
    role_id     BIGINT    NOT NULL COMMENT '角色ID',
    group_id    BIGINT    NOT NULL COMMENT '编排目录ID',
    create_time TIMESTAMP NOT NULL COMMENT '创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_role_cat (role_id, group_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='角色通道目录数据权限表';

-- 5. 云端录像计划表
CREATE TABLE IF NOT EXISTS gb_record_plan (
    id             BIGINT       NOT NULL COMMENT '雪花主键',
    tenant_id      BIGINT       NOT NULL DEFAULT 1 COMMENT '租户ID',
    plan_name      VARCHAR(128) NOT NULL COMMENT '计划名称',
    device_id      VARCHAR(32)  NOT NULL COMMENT '设备编码',
    channel_id     VARCHAR(32)  NOT NULL COMMENT '通道编码',
    plan_type      VARCHAR(32)  NOT NULL DEFAULT 'ALL_DAY' COMMENT 'ALL_DAY/WORKDAY/ALARM',
    retention_days INT          NOT NULL DEFAULT 30  COMMENT '录像保留天数',
    slice_seconds  INT          NOT NULL DEFAULT 300 COMMENT 'MP4切片时长(秒)',
    enabled        SMALLINT     NOT NULL DEFAULT 1   COMMENT '0停用/1启用',
    deleted        SMALLINT     NOT NULL DEFAULT 0   COMMENT '逻辑删除',
    create_time    TIMESTAMP    NOT NULL COMMENT '创建时间',
    update_time    TIMESTAMP    NOT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_gb_rec_plan_dev_ch (device_id, channel_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='云端录像计划表';

-- 6. 云端录像 MP4 切片索引表
CREATE TABLE IF NOT EXISTS gb_cloud_record (
    id              BIGINT       NOT NULL COMMENT '雪花主键',
    tenant_id       BIGINT       NOT NULL DEFAULT 1 COMMENT '租户ID',
    app             VARCHAR(32)  NOT NULL DEFAULT 'rtp' COMMENT '应用名',
    stream_id       VARCHAR(128) NOT NULL COMMENT '流ID',
    device_id       VARCHAR(32)  NULL     COMMENT '设备编码',
    channel_id      VARCHAR(32)  NULL     COMMENT '通道编码',
    media_server_id VARCHAR(64)  NOT NULL COMMENT '流媒体节点ID',
    file_name       VARCHAR(255) NOT NULL COMMENT '文件名',
    file_path       VARCHAR(512) NOT NULL COMMENT '物理路径',
    play_url        VARCHAR(512) NULL     COMMENT 'HTTP点播下载地址',
    file_size       BIGINT       NOT NULL DEFAULT 0 COMMENT '文件字节大小',
    duration_ms     BIGINT       NOT NULL DEFAULT 0 COMMENT '时长(毫秒)',
    start_time      TIMESTAMP    NOT NULL COMMENT '切片开始时间',
    end_time        TIMESTAMP    NOT NULL COMMENT '切片结束时间',
    record_source   VARCHAR(32)  NOT NULL DEFAULT 'PLAN' COMMENT 'PLAN/ALARM/MANUAL',
    sm3_hash        VARCHAR(128) NULL     COMMENT '文件完整性SM3摘要',
    create_time     TIMESTAMP    NOT NULL COMMENT '入库时间',
    PRIMARY KEY (id),
    KEY idx_gb_cloud_rec_ch_time (device_id, channel_id, start_time),
    KEY idx_gb_cloud_rec_start (start_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='云端录像索引表';

-- 7. 视频质量诊断 (VQD) 巡检日志表
CREATE TABLE IF NOT EXISTS gb_vqd_task_log (
    id               BIGINT        NOT NULL COMMENT '雪花主键',
    tenant_id        BIGINT        NOT NULL DEFAULT 1 COMMENT '租户ID',
    device_id        VARCHAR(32)   NOT NULL COMMENT '设备编码',
    channel_id       VARCHAR(32)   NOT NULL COMMENT '通道编码',
    channel_name     VARCHAR(128)  NULL     COMMENT '通道名称',
    online_ok        SMALLINT      NOT NULL DEFAULT 0 COMMENT '是否在线',
    diagnosis_status VARCHAR(32)   NOT NULL COMMENT 'NORMAL/OFFLINE/BLACK_SCREEN/BRIGHT_ABNORMAL/COLOR_CAST/BLUR/SNAP_FAILED',
    image_score      INT           NOT NULL DEFAULT 0 COMMENT '综合健康评分0-100',
    brightness_avg   DECIMAL(6,2)  NULL     COMMENT '平均亮度(0-255)',
    sharpness_score  DECIMAL(8,2)  NULL     COMMENT '拉普拉斯清晰度分值',
    diagnosis_detail VARCHAR(512)  NULL     COMMENT '诊断详情',
    checked_time     TIMESTAMP     NOT NULL COMMENT '巡检时间',
    PRIMARY KEY (id),
    KEY idx_gb_vqd_time (checked_time),
    KEY idx_gb_vqd_dev_ch (device_id, channel_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='视频质量诊断巡检表';

-- 8. 开放平台 OpenAPI 第三方应用凭证表
CREATE TABLE IF NOT EXISTS sys_open_app (
    id          BIGINT       NOT NULL COMMENT '雪花主键',
    tenant_id   BIGINT       NOT NULL DEFAULT 1 COMMENT '租户ID',
    app_name    VARCHAR(128) NOT NULL COMMENT '接入应用名称',
    app_key     VARCHAR(64)  NOT NULL COMMENT 'AppKey',
    app_secret  VARCHAR(128) NOT NULL COMMENT 'AppSecret',
    allowed_ips VARCHAR(255) NULL     COMMENT 'IP白名单(逗号分隔,空为不限)',
    webhook_url VARCHAR(512) NULL     COMMENT '事件回调URL',
    enabled     SMALLINT     NOT NULL DEFAULT 1 COMMENT '0停用/1启用',
    expire_time TIMESTAMP    NULL     COMMENT '到期时间',
    deleted     SMALLINT     NOT NULL DEFAULT 0 COMMENT '逻辑删除',
    create_time TIMESTAMP    NOT NULL COMMENT '创建时间',
    update_time TIMESTAMP    NOT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_open_app_key (app_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='开放平台应用凭证表';

-- 9. 国密 SM2 商业 License 授权表
CREATE TABLE IF NOT EXISTS sys_license (
    id                  BIGINT       NOT NULL COMMENT '雪花主键',
    customer_name       VARCHAR(128) NOT NULL COMMENT '授权客户名称',
    machine_fingerprint VARCHAR(64)  NOT NULL COMMENT '绑定硬件指纹',
    max_channels        INT          NOT NULL DEFAULT 500 COMMENT '最大授权通道数',
    max_streams         INT          NOT NULL DEFAULT 100 COMMENT '最大并发流数',
    enabled_modules     VARCHAR(255) NOT NULL COMMENT '授权模块列表',
    issue_time          TIMESTAMP    NOT NULL COMMENT '签发时间',
    expire_time         TIMESTAMP    NOT NULL COMMENT '到期时间',
    sm2_public_key      VARCHAR(255) NOT NULL COMMENT 'SM2验签公钥',
    sm2_signature       TEXT         NOT NULL COMMENT 'SM2签名(Base64)',
    raw_payload         TEXT         NOT NULL COMMENT '签名前原始载荷',
    create_time         TIMESTAMP    NOT NULL COMMENT '导入时间',
    update_time         TIMESTAMP    NOT NULL COMMENT '更新时间',
    PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='国密SM2商业License授权表';

-- 初始化默认根租户
INSERT INTO sys_tenant (
    id, tenant_code, tenant_name, contact_name, max_devices, max_streams, enabled, deleted, version, create_time, update_time
) VALUES (
    1, 'default', '默认总部租户', '系统管理员', 2000, 500, 1, 0, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
) ON DUPLICATE KEY UPDATE update_time = CURRENT_TIMESTAMP;
