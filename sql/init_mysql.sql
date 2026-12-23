-- =============================================================================
-- GB/T 28181 (2016/2022) 国标视频平台初始化脚本 (MySQL 8.0)
-- 设计原则: 严格遵循信创多数据库兼容规范（全小写蛇形命名、无保留字冲突、
--           无自增主键依赖、无 MySQL 专有类型），后续可平滑迁移至 DM8/KingbaseES/openGauss
-- =============================================================================

CREATE DATABASE IF NOT EXISTS gb28181_platform DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE gb28181_platform;

-- 1. 国标设备主表
CREATE TABLE IF NOT EXISTS gb_device (
    id                 BIGINT       NOT NULL COMMENT '雪花主键',
    tenant_id          BIGINT       NOT NULL DEFAULT 1 COMMENT '租户ID',
    device_id          VARCHAR(32)  NOT NULL COMMENT '国标20位设备编码',
    device_name        VARCHAR(128) NULL     COMMENT '设备名称',
    device_type        VARCHAR(32)  NOT NULL DEFAULT 'IPC' COMMENT '接入类型: IPC/NVR/SUB_PLATFORM',
    manufacturer       VARCHAR(64)  NULL     COMMENT '厂商',
    model              VARCHAR(64)  NULL     COMMENT '型号',
    firmware           VARCHAR(64)  NULL     COMMENT '固件版本',
    gb_version         VARCHAR(16)  NOT NULL DEFAULT '2016' COMMENT '协议版本: 2016/2022',
    auth_algorithm     VARCHAR(16)  NOT NULL DEFAULT 'MD5'  COMMENT '认证算法: MD5/SM3',
    register_password  VARCHAR(128) NULL     COMMENT '独立注册密码',
    sip_transport      VARCHAR(16)  NOT NULL DEFAULT 'UDP'  COMMENT '信令传输: UDP/TCP',
    stream_mode        VARCHAR(32)  NOT NULL DEFAULT 'TCP_PASSIVE' COMMENT '推流模式: UDP/TCP_PASSIVE/TCP_ACTIVE',
    charset            VARCHAR(16)  NOT NULL DEFAULT 'GB2312' COMMENT 'XML字符集: GB2312/UTF-8',
    remote_ip          VARCHAR(64)  NULL     COMMENT 'NAT修正后的源IP',
    remote_port        INT          NULL     COMMENT 'NAT修正后的源端口',
    expires            INT          NOT NULL DEFAULT 3600 COMMENT '注册有效期(秒)',
    subscribe_cycle    INT          NOT NULL DEFAULT 0    COMMENT '目录订阅周期(秒)',
    online_status      SMALLINT     NOT NULL DEFAULT 0 COMMENT '在线状态: 0离线/1在线',
    media_server_id    VARCHAR(64)  NULL     COMMENT '绑定流媒体节点ID',
    register_time      TIMESTAMP    NULL     COMMENT '最近注册时间',
    keepalive_time     TIMESTAMP    NULL     COMMENT '最近心跳时间',
    deleted            SMALLINT     NOT NULL DEFAULT 0 COMMENT '逻辑删除',
    version            INT          NOT NULL DEFAULT 0 COMMENT '乐观锁',
    create_time        TIMESTAMP    NOT NULL COMMENT '创建时间',
    update_time        TIMESTAMP    NOT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_gb_device_device_id (device_id),
    KEY idx_gb_device_online (online_status, keepalive_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='国标设备主表';

-- 2. 设备通道表
CREATE TABLE IF NOT EXISTS gb_device_channel (
    id                 BIGINT        NOT NULL COMMENT '雪花主键',
    device_id          VARCHAR(32)   NOT NULL COMMENT '所属设备编码',
    channel_id         VARCHAR(32)   NOT NULL COMMENT '国标20位通道编码',
    channel_name       VARCHAR(128)  NULL     COMMENT '通道名称',
    manufacturer       VARCHAR(64)   NULL     COMMENT '厂商',
    model              VARCHAR(64)   NULL     COMMENT '型号',
    civil_code         VARCHAR(32)   NULL     COMMENT '行政区划编码',
    address            VARCHAR(255)  NULL     COMMENT '安装地址',
    parent_id          VARCHAR(32)   NULL     COMMENT '父级编码/业务分组ID',
    ptz_type           SMALLINT      NULL     DEFAULT 3 COMMENT '云台类型: 1球机/2半球/3固定枪机/4遥控枪机',
    online_status      SMALLINT      NOT NULL DEFAULT 0 COMMENT '在线状态: 0离线/1在线',
    longitude          DECIMAL(10,6) NULL     COMMENT '经度',
    latitude           DECIMAL(10,6) NULL     COMMENT '纬度',
    has_audio          SMALLINT      NOT NULL DEFAULT 1 COMMENT '是否含音频: 0否/1是',
    stream_number_list VARCHAR(64)   NULL     COMMENT 'GB2022多码流能力标识',
    ext_attrs          TEXT          NULL     COMMENT 'GB2022扩展属性JSON',
    create_time        TIMESTAMP     NOT NULL COMMENT '创建时间',
    update_time        TIMESTAMP     NOT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_gb_channel_dev_ch (device_id, channel_id),
    KEY idx_gb_channel_parent (parent_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='国标设备通道表';

-- 3. 流媒体节点表
CREATE TABLE IF NOT EXISTS gb_media_server (
    id                  BIGINT       NOT NULL COMMENT '雪花主键',
    server_id           VARCHAR(64)  NOT NULL COMMENT 'ZLM节点标识',
    api_ip              VARCHAR(64)  NOT NULL COMMENT 'API内网IP',
    sdp_ip              VARCHAR(64)  NOT NULL COMMENT 'SDP设备推流可达IP',
    stream_ip           VARCHAR(128) NOT NULL COMMENT '客户端拉流IP/域名',
    http_port           INT          NOT NULL DEFAULT 8080 COMMENT 'HTTP端口',
    https_port          INT          NULL     DEFAULT 8443 COMMENT 'HTTPS端口',
    rtmp_port           INT          NULL     DEFAULT 1935 COMMENT 'RTMP端口',
    rtsp_port           INT          NULL     DEFAULT 554  COMMENT 'RTSP端口',
    rtp_multi_port      SMALLINT     NOT NULL DEFAULT 1    COMMENT '0固定单端口/1动态端口池',
    rtp_single_port     INT          NOT NULL DEFAULT 10000 COMMENT '固定单端口',
    rtp_port_range      VARCHAR(32)  NOT NULL DEFAULT '30000-30500' COMMENT '动态端口池范围',
    api_secret          VARCHAR(128) NOT NULL COMMENT 'ZLM API密钥',
    weight              INT          NOT NULL DEFAULT 100  COMMENT '负载权重',
    online_status       SMALLINT     NOT NULL DEFAULT 1    COMMENT '0离线/1在线',
    last_keepalive_time TIMESTAMP    NULL     COMMENT '最近心跳时间',
    create_time         TIMESTAMP    NOT NULL COMMENT '创建时间',
    update_time         TIMESTAMP    NOT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_gb_media_server_id (server_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='流媒体节点配置表';

-- 4. 设备告警记录表
CREATE TABLE IF NOT EXISTS gb_alarm_record (
    id             BIGINT       NOT NULL COMMENT '雪花主键',
    device_id      VARCHAR(32)  NOT NULL COMMENT '设备编码',
    channel_id     VARCHAR(32)  NULL     COMMENT '通道编码',
    alarm_priority SMALLINT     NOT NULL DEFAULT 4 COMMENT '告警级别1-4',
    alarm_method   SMALLINT     NOT NULL DEFAULT 2 COMMENT '告警方式1-7',
    alarm_desc     VARCHAR(512) NULL     COMMENT '告警描述',
    alarm_time     TIMESTAMP    NOT NULL COMMENT '告警发生时间',
    snap_url       VARCHAR(512) NULL     COMMENT '联动抓拍图片地址',
    create_time    TIMESTAMP    NOT NULL COMMENT '入库时间',
    PRIMARY KEY (id),
    KEY idx_gb_alarm_dev_time (device_id, alarm_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='国标告警记录表';

-- 5. 上级国标级联平台表
CREATE TABLE IF NOT EXISTS gb_parent_platform (
    id                 BIGINT       NOT NULL COMMENT '雪花主键',
    platform_name      VARCHAR(128) NOT NULL COMMENT '上级平台名称',
    server_gb_id       VARCHAR(32)  NOT NULL COMMENT '上级平台国标编码',
    server_gb_domain   VARCHAR(32)  NOT NULL COMMENT '上级平台国标域',
    server_ip          VARCHAR(64)  NOT NULL COMMENT '上级SIP IP',
    server_port        INT          NOT NULL DEFAULT 5060 COMMENT '上级SIP端口',
    device_gb_id       VARCHAR(32)  NOT NULL COMMENT '本级向上级注册编码',
    register_password  VARCHAR(128) NOT NULL COMMENT '级联注册密码',
    gb_version         VARCHAR(16)  NOT NULL DEFAULT '2016' COMMENT '协议版本: 2016/2022',
    auth_algorithm     VARCHAR(16)  NOT NULL DEFAULT 'MD5'  COMMENT '认证算法: MD5/SM3',
    sip_transport      VARCHAR(16)  NOT NULL DEFAULT 'UDP'  COMMENT 'UDP/TCP',
    charset            VARCHAR(16)  NOT NULL DEFAULT 'GB2312' COMMENT '字符集',
    expires            INT          NOT NULL DEFAULT 3600 COMMENT '注册周期(秒)',
    keepalive_interval INT          NOT NULL DEFAULT 60   COMMENT '心跳周期(秒)',
    enabled            SMALLINT     NOT NULL DEFAULT 0    COMMENT '0停用/1启用',
    online_status      SMALLINT     NOT NULL DEFAULT 0    COMMENT '0离线/1在线',
    last_register_time TIMESTAMP    NULL     COMMENT '最近注册时间',
    create_time        TIMESTAMP    NOT NULL COMMENT '创建时间',
    update_time        TIMESTAMP    NOT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_gb_parent_server_id (server_gb_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='上级国标级联平台表';

-- 6. 级联共享通道关联表
CREATE TABLE IF NOT EXISTS gb_platform_channel_rel (
    id          BIGINT       NOT NULL COMMENT '雪花主键',
    platform_id BIGINT       NOT NULL COMMENT '上级平台主键ID',
    group_id    BIGINT       NULL     COMMENT '推送归属编排目录ID',
    device_id   VARCHAR(32)  NOT NULL COMMENT '设备编码',
    channel_id  VARCHAR(32)  NOT NULL COMMENT '通道编码',
    custom_name VARCHAR(128) NULL     COMMENT '推送上级展示别名',
    create_time TIMESTAMP    NOT NULL COMMENT '创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_gb_plat_ch (platform_id, device_id, channel_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='级联共享通道关联表';

-- 6.1 虚拟目录编排树表
CREATE TABLE IF NOT EXISTS gb_catalog_group (
    id                BIGINT       NOT NULL COMMENT '雪花主键',
    group_code        VARCHAR(32)  NOT NULL COMMENT '20位国标虚拟目录编码',
    group_name        VARCHAR(128) NOT NULL COMMENT '目录名称',
    parent_id         BIGINT       NOT NULL DEFAULT 0 COMMENT '父节点ID(根节点为0)',
    parent_code       VARCHAR(32)  NULL     COMMENT '父节点国标编码',
    business_group_id VARCHAR(32)  NULL     COMMENT '所属顶级业务分组编码(215)',
    sort_order        INT          NOT NULL DEFAULT 0 COMMENT '排序号',
    remark            VARCHAR(255) NULL     COMMENT '备注',
    create_time       TIMESTAMP    NOT NULL COMMENT '创建时间',
    update_time       TIMESTAMP    NOT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_gb_catalog_group_code (group_code),
    KEY idx_gb_catalog_parent (parent_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='国标虚拟目录编排树表';

-- 6.2 编排目录与物理通道挂载关系表
CREATE TABLE IF NOT EXISTS gb_catalog_channel_rel (
    id             BIGINT       NOT NULL COMMENT '雪花主键',
    group_id       BIGINT       NOT NULL COMMENT '所属编排目录ID',
    device_id      VARCHAR(32)  NOT NULL COMMENT '物理设备/下级平台编码',
    channel_id     VARCHAR(32)  NOT NULL COMMENT '物理通道编码',
    custom_name    VARCHAR(128) NULL     COMMENT '编排别名',
    custom_gb_code VARCHAR(32)  NULL     COMMENT '自定义映射国标编码',
    sort_order     INT          NOT NULL DEFAULT 0 COMMENT '排序号',
    create_time    TIMESTAMP    NOT NULL COMMENT '创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_gb_cat_ch_rel (group_id, device_id, channel_id),
    KEY idx_gb_cat_ch_group (group_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='编排目录与通道挂载关系表';

-- 7. 系统用户表
CREATE TABLE IF NOT EXISTS sys_user (
    id              BIGINT       NOT NULL COMMENT '雪花主键',
    tenant_id       BIGINT       NOT NULL DEFAULT 1 COMMENT '租户ID',
    username        VARCHAR(64)  NOT NULL COMMENT '登录账号',
    password_hash   VARCHAR(128) NOT NULL COMMENT 'SM3加盐摘要',
    password_salt   VARCHAR(64)  NOT NULL COMMENT '随机盐',
    nickname        VARCHAR(64)  NOT NULL COMMENT '显示昵称',
    role_code       VARCHAR(32)  NOT NULL DEFAULT 'OPERATOR' COMMENT 'ADMIN/SECURITY/AUDITOR/OPERATOR',
    enabled         SMALLINT     NOT NULL DEFAULT 1 COMMENT '0禁用/1启用',
    last_login_time TIMESTAMP    NULL     COMMENT '最后登录时间',
    create_time     TIMESTAMP    NOT NULL COMMENT '创建时间',
    update_time     TIMESTAMP    NOT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_user_username (username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系统用户表';

-- 8. 安全审计日志表
CREATE TABLE IF NOT EXISTS sys_audit_log (
    id             BIGINT       NOT NULL COMMENT '雪花主键',
    username       VARCHAR(64)  NOT NULL COMMENT '操作人',
    action_name    VARCHAR(128) NOT NULL COMMENT '操作动作',
    request_method VARCHAR(16)  NOT NULL COMMENT 'HTTP方法',
    request_uri    VARCHAR(255) NOT NULL COMMENT '请求路径',
    client_ip      VARCHAR(64)  NULL     COMMENT '客户端IP',
    detail         VARCHAR(512) NULL     COMMENT '操作详情',
    result_status  SMALLINT     NOT NULL DEFAULT 1 COMMENT '0失败/1成功',
    integrity_hash VARCHAR(128) NOT NULL COMMENT 'SM3防篡改校验摘要',
    create_time    TIMESTAMP    NOT NULL COMMENT '操作时间',
    PRIMARY KEY (id),
    KEY idx_sys_audit_time (create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='安全审计日志表';

-- 9. 多厂商 SDK / 私有协议设备接入表
CREATE TABLE IF NOT EXISTS gb_sdk_device (
    id                   BIGINT       NOT NULL COMMENT '雪花主键',
    device_name          VARCHAR(128) NOT NULL COMMENT '设备名称',
    vendor_code          VARCHAR(32)  NOT NULL COMMENT '厂商驱动编码: HIKVISION/DAHUA/RTSP_GENERIC',
    access_mode          VARCHAR(32)  NOT NULL DEFAULT 'PROTOCOL_HTTP_RTSP' COMMENT 'PROTOCOL_HTTP_RTSP/NATIVE_JNA_SDK',
    host_ip              VARCHAR(64)  NOT NULL COMMENT '设备IP',
    manage_port          INT          NOT NULL DEFAULT 80  COMMENT '管理/SDK端口',
    rtsp_port            INT          NOT NULL DEFAULT 554 COMMENT 'RTSP取流端口',
    username             VARCHAR(64)  NULL     COMMENT '设备登录账号',
    password             VARCHAR(128) NULL     COMMENT '设备登录密码',
    channel_count        INT          NOT NULL DEFAULT 1   COMMENT '通道数量',
    gb_virtual_device_id VARCHAR(32)  NULL     COMMENT '映射国标虚拟设备ID(SDK转国标)',
    media_server_id      VARCHAR(64)  NULL     COMMENT '绑定流媒体节点ID',
    ext_config           TEXT         NULL     COMMENT '厂商扩展配置JSON',
    online_status        SMALLINT     NOT NULL DEFAULT 0   COMMENT '0离线/1在线',
    last_error           VARCHAR(255) NULL     COMMENT '最近探测错误信息',
    last_check_time      TIMESTAMP    NULL     COMMENT '最近连通探测时间',
    create_time          TIMESTAMP    NOT NULL COMMENT '创建时间',
    update_time          TIMESTAMP    NOT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_gb_sdk_vendor (vendor_code, online_status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='多厂商SDK设备接入表';

-- 初始化默认本地 ZLMediaKit 节点（按实际部署环境修改 sdp_ip / stream_ip）
INSERT INTO gb_media_server (
    id, server_id, api_ip, sdp_ip, stream_ip, http_port, https_port, rtmp_port, rtsp_port,
    rtp_multi_port, rtp_single_port, rtp_port_range, api_secret, weight, online_status,
    create_time, update_time
) VALUES (
    1000000000000000001, 'zlm-node-1', 'zlmediakit', '127.0.0.1', '127.0.0.1', 8080, 8443, 1935, 554,
    1, 10000, '30000-30500', 'gb28181_zlm_secret_2026_xinchuang', 100, 1,
    CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
) ON DUPLICATE KEY UPDATE update_time = CURRENT_TIMESTAMP;

-- 10. 企业级多租户、三员分立RBAC、云端录像、质量诊断、开放平台与SM2商业授权表 (v2.0)
CREATE TABLE IF NOT EXISTS sys_tenant (
    id            BIGINT       NOT NULL COMMENT '雪花主键',
    tenant_code   VARCHAR(64)  NOT NULL COMMENT '租户编码',
    tenant_name   VARCHAR(128) NOT NULL COMMENT '租户名称',
    contact_name  VARCHAR(64)  NULL     COMMENT '联系人',
    contact_phone VARCHAR(32)  NULL     COMMENT '联系电话',
    max_devices   INT          NOT NULL DEFAULT 500 COMMENT '设备配额',
    max_streams   INT          NOT NULL DEFAULT 100 COMMENT '并发流配额',
    expire_time   TIMESTAMP    NULL     COMMENT '到期时间',
    enabled       SMALLINT     NOT NULL DEFAULT 1 COMMENT '0停用/1启用',
    deleted       SMALLINT     NOT NULL DEFAULT 0 COMMENT '逻辑删除',
    version       INT          NOT NULL DEFAULT 0 COMMENT '乐观锁',
    created_by    VARCHAR(64)  NULL     COMMENT '创建人',
    updated_by    VARCHAR(64)  NULL     COMMENT '更新人',
    create_time   TIMESTAMP    NOT NULL COMMENT '创建时间',
    update_time   TIMESTAMP    NOT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_tenant_code (tenant_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='企业多租户表';

CREATE TABLE IF NOT EXISTS sys_role (
    id                BIGINT       NOT NULL COMMENT '雪花主键',
    tenant_id         BIGINT       NOT NULL DEFAULT 1 COMMENT '租户ID',
    role_code         VARCHAR(32)  NOT NULL COMMENT '角色编码',
    role_name         VARCHAR(64)  NOT NULL COMMENT '角色名称',
    data_scope        VARCHAR(32)  NOT NULL DEFAULT 'ALL' COMMENT '数据范围',
    can_live          SMALLINT     NOT NULL DEFAULT 1,
    can_playback      SMALLINT     NOT NULL DEFAULT 1,
    can_ptz           SMALLINT     NOT NULL DEFAULT 1,
    can_download      SMALLINT     NOT NULL DEFAULT 1,
    can_manage_device SMALLINT     NOT NULL DEFAULT 0,
    can_view_audit    SMALLINT     NOT NULL DEFAULT 0,
    remark            VARCHAR(255) NULL,
    deleted           SMALLINT     NOT NULL DEFAULT 0,
    create_time       TIMESTAMP    NOT NULL,
    update_time       TIMESTAMP    NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_role_tenant_code (tenant_id, role_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='角色与三员分立权限表';

CREATE TABLE IF NOT EXISTS sys_role_catalog_rel (
    id          BIGINT    NOT NULL,
    role_id     BIGINT    NOT NULL,
    group_id    BIGINT    NOT NULL,
    create_time TIMESTAMP NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_role_cat (role_id, group_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='角色通道目录数据权限表';

CREATE TABLE IF NOT EXISTS gb_record_plan (
    id             BIGINT       NOT NULL,
    tenant_id      BIGINT       NOT NULL DEFAULT 1,
    plan_name      VARCHAR(128) NOT NULL,
    device_id      VARCHAR(32)  NOT NULL,
    channel_id     VARCHAR(32)  NOT NULL,
    plan_type      VARCHAR(32)  NOT NULL DEFAULT 'ALL_DAY',
    retention_days INT          NOT NULL DEFAULT 30,
    slice_seconds  INT          NOT NULL DEFAULT 300,
    enabled        SMALLINT     NOT NULL DEFAULT 1,
    deleted        SMALLINT     NOT NULL DEFAULT 0,
    create_time    TIMESTAMP    NOT NULL,
    update_time    TIMESTAMP    NOT NULL,
    PRIMARY KEY (id),
    KEY idx_gb_rec_plan_dev_ch (device_id, channel_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='云端录像计划表';

CREATE TABLE IF NOT EXISTS gb_cloud_record (
    id              BIGINT       NOT NULL,
    tenant_id       BIGINT       NOT NULL DEFAULT 1,
    app             VARCHAR(32)  NOT NULL DEFAULT 'rtp',
    stream_id       VARCHAR(128) NOT NULL,
    device_id       VARCHAR(32)  NULL,
    channel_id      VARCHAR(32)  NULL,
    media_server_id VARCHAR(64)  NOT NULL,
    file_name       VARCHAR(255) NOT NULL,
    file_path       VARCHAR(512) NOT NULL,
    play_url        VARCHAR(512) NULL,
    file_size       BIGINT       NOT NULL DEFAULT 0,
    duration_ms     BIGINT       NOT NULL DEFAULT 0,
    start_time      TIMESTAMP    NOT NULL,
    end_time        TIMESTAMP    NOT NULL,
    record_source   VARCHAR(32)  NOT NULL DEFAULT 'PLAN',
    sm3_hash        VARCHAR(128) NULL,
    create_time     TIMESTAMP    NOT NULL,
    PRIMARY KEY (id),
    KEY idx_gb_cloud_rec_ch_time (device_id, channel_id, start_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='云端录像索引表';

CREATE TABLE IF NOT EXISTS gb_vqd_task_log (
    id               BIGINT        NOT NULL,
    tenant_id        BIGINT        NOT NULL DEFAULT 1,
    device_id        VARCHAR(32)   NOT NULL,
    channel_id       VARCHAR(32)   NOT NULL,
    channel_name     VARCHAR(128)  NULL,
    online_ok        SMALLINT      NOT NULL DEFAULT 0,
    diagnosis_status VARCHAR(32)   NOT NULL,
    image_score      INT           NOT NULL DEFAULT 0,
    brightness_avg   DECIMAL(6,2)  NULL,
    sharpness_score  DECIMAL(8,2)  NULL,
    diagnosis_detail VARCHAR(512)  NULL,
    checked_time     TIMESTAMP     NOT NULL,
    PRIMARY KEY (id),
    KEY idx_gb_vqd_time (checked_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='视频质量诊断巡检表';

CREATE TABLE IF NOT EXISTS sys_open_app (
    id          BIGINT       NOT NULL,
    tenant_id   BIGINT       NOT NULL DEFAULT 1,
    app_name    VARCHAR(128) NOT NULL,
    app_key     VARCHAR(64)  NOT NULL,
    app_secret  VARCHAR(128) NOT NULL,
    allowed_ips VARCHAR(255) NULL,
    webhook_url VARCHAR(512) NULL,
    enabled     SMALLINT     NOT NULL DEFAULT 1,
    expire_time TIMESTAMP    NULL,
    deleted     SMALLINT     NOT NULL DEFAULT 0,
    create_time TIMESTAMP    NOT NULL,
    update_time TIMESTAMP    NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_open_app_key (app_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='开放平台应用凭证表';

CREATE TABLE IF NOT EXISTS sys_license (
    id                  BIGINT       NOT NULL,
    customer_name       VARCHAR(128) NOT NULL,
    machine_fingerprint VARCHAR(64)  NOT NULL,
    max_channels        INT          NOT NULL DEFAULT 500,
    max_streams         INT          NOT NULL DEFAULT 100,
    enabled_modules     VARCHAR(255) NOT NULL,
    issue_time          TIMESTAMP    NOT NULL,
    expire_time         TIMESTAMP    NOT NULL,
    sm2_public_key      VARCHAR(255) NOT NULL,
    sm2_signature       TEXT         NOT NULL,
    raw_payload         TEXT         NOT NULL,
    create_time         TIMESTAMP    NOT NULL,
    update_time         TIMESTAMP    NOT NULL,
    PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='国密SM2商业License授权表';

INSERT INTO sys_tenant (
    id, tenant_code, tenant_name, contact_name, max_devices, max_streams, enabled, deleted, version, create_time, update_time
) VALUES (
    1, 'default', '默认总部租户', '系统管理员', 2000, 500, 1, 0, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
) ON DUPLICATE KEY UPDATE update_time = CURRENT_TIMESTAMP;

-- 11. 系统分组配置中心表 (v3.0)
CREATE TABLE IF NOT EXISTS sys_config (
    id           BIGINT       NOT NULL COMMENT '雪花主键',
    config_group VARCHAR(32)  NOT NULL COMMENT '配置域',
    config_key   VARCHAR(64)  NOT NULL COMMENT '配置键名',
    config_value VARCHAR(512) NULL     COMMENT '配置值',
    value_type   VARCHAR(16)  NOT NULL DEFAULT 'STRING',
    label        VARCHAR(128) NOT NULL COMMENT '展示名',
    description  VARCHAR(255) NULL     COMMENT '说明',
    restart_req  SMALLINT     NOT NULL DEFAULT 0,
    sort_order   INT          NOT NULL DEFAULT 0,
    updated_by   VARCHAR(64)  NULL,
    update_time  TIMESTAMP    NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_config_key (config_group, config_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系统分组配置中心表';
