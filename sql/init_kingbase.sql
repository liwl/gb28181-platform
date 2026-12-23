-- =============================================================================
-- GB/T 28181 (2016/2022) 国标视频平台信创迁移脚本 - 人大金仓 KingbaseES / openGauss
-- =============================================================================

CREATE TABLE IF NOT EXISTS gb_device (
    id                 BIGINT       PRIMARY KEY,
    tenant_id          BIGINT       NOT NULL DEFAULT 1,
    device_id          VARCHAR(32)  NOT NULL UNIQUE,
    device_name        VARCHAR(128),
    device_type        VARCHAR(32)  NOT NULL DEFAULT 'IPC',
    manufacturer       VARCHAR(64),
    model              VARCHAR(64),
    firmware           VARCHAR(64),
    gb_version         VARCHAR(16)  NOT NULL DEFAULT '2016',
    auth_algorithm     VARCHAR(16)  NOT NULL DEFAULT 'MD5',
    register_password  VARCHAR(128),
    sip_transport      VARCHAR(16)  NOT NULL DEFAULT 'UDP',
    stream_mode        VARCHAR(32)  NOT NULL DEFAULT 'TCP_PASSIVE',
    charset            VARCHAR(16)  NOT NULL DEFAULT 'GB2312',
    remote_ip          VARCHAR(64),
    remote_port        INT,
    expires            INT          NOT NULL DEFAULT 3600,
    subscribe_cycle    INT          NOT NULL DEFAULT 0,
    online_status      SMALLINT     NOT NULL DEFAULT 0,
    media_server_id    VARCHAR(64),
    register_time      TIMESTAMP,
    keepalive_time     TIMESTAMP,
    create_time        TIMESTAMP    NOT NULL,
    update_time        TIMESTAMP    NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_gb_device_online ON gb_device (online_status, keepalive_time);

CREATE TABLE IF NOT EXISTS gb_device_channel (
    id                 BIGINT        PRIMARY KEY,
    tenant_id          BIGINT        NOT NULL DEFAULT 1,
    device_id          VARCHAR(32)   NOT NULL,
    channel_id         VARCHAR(32)   NOT NULL,
    channel_name       VARCHAR(128),
    manufacturer       VARCHAR(64),
    model              VARCHAR(64),
    civil_code         VARCHAR(32),
    address            VARCHAR(255),
    parent_id          VARCHAR(32),
    ptz_type           SMALLINT      DEFAULT 3,
    online_status      SMALLINT      NOT NULL DEFAULT 0,
    longitude          DECIMAL(10,6),
    latitude           DECIMAL(10,6),
    has_audio          SMALLINT      NOT NULL DEFAULT 1,
    stream_number_list VARCHAR(64),
    ext_attrs          TEXT,
    create_time        TIMESTAMP     NOT NULL,
    update_time        TIMESTAMP     NOT NULL,
    UNIQUE (device_id, channel_id)
);
CREATE INDEX IF NOT EXISTS idx_gb_channel_parent ON gb_device_channel (parent_id);

CREATE TABLE IF NOT EXISTS gb_media_server (
    id                  BIGINT       PRIMARY KEY,
    server_id           VARCHAR(64)  NOT NULL UNIQUE,
    api_ip              VARCHAR(64)  NOT NULL,
    sdp_ip              VARCHAR(64)  NOT NULL,
    stream_ip           VARCHAR(128) NOT NULL,
    http_port           INT          NOT NULL DEFAULT 8080,
    https_port          INT          DEFAULT 8443,
    rtmp_port           INT          DEFAULT 1935,
    rtsp_port           INT          DEFAULT 554,
    rtp_multi_port      SMALLINT     NOT NULL DEFAULT 1,
    rtp_single_port     INT          NOT NULL DEFAULT 10000,
    rtp_port_range      VARCHAR(32)  NOT NULL DEFAULT '30000-30500',
    api_secret          VARCHAR(128) NOT NULL,
    weight              INT          NOT NULL DEFAULT 100,
    online_status       SMALLINT     NOT NULL DEFAULT 1,
    last_keepalive_time TIMESTAMP,
    create_time         TIMESTAMP    NOT NULL,
    update_time         TIMESTAMP    NOT NULL
);

-- v3.0 五域持久化配置中心表 (KingbaseES / openGauss)
CREATE TABLE IF NOT EXISTS sys_config (
    id           BIGINT       PRIMARY KEY,
    config_group VARCHAR(32)  NOT NULL,
    config_key   VARCHAR(64)  NOT NULL,
    config_value VARCHAR(512),
    value_type   VARCHAR(16)  NOT NULL DEFAULT 'STRING',
    label        VARCHAR(128) NOT NULL,
    description  VARCHAR(255),
    restart_req  SMALLINT     NOT NULL DEFAULT 0,
    sort_order   INT          NOT NULL DEFAULT 0,
    updated_by   VARCHAR(64),
    update_time  TIMESTAMP    NOT NULL,
    UNIQUE (config_group, config_key)
);

CREATE TABLE IF NOT EXISTS gb_alarm_record (
    id             BIGINT       PRIMARY KEY,
    tenant_id      BIGINT       NOT NULL DEFAULT 1,
    device_id      VARCHAR(32)  NOT NULL,
    channel_id     VARCHAR(32),
    alarm_priority SMALLINT     NOT NULL DEFAULT 4,
    alarm_method   SMALLINT     NOT NULL DEFAULT 2,
    alarm_desc     VARCHAR(512),
    alarm_time     TIMESTAMP    NOT NULL,
    snap_url       VARCHAR(512),
    create_time    TIMESTAMP    NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_gb_alarm_dev_time ON gb_alarm_record (device_id, alarm_time);

CREATE TABLE IF NOT EXISTS gb_parent_platform (
    id                 BIGINT       PRIMARY KEY,
    tenant_id          BIGINT       NOT NULL DEFAULT 1,
    platform_name      VARCHAR(128) NOT NULL,
    server_gb_id       VARCHAR(32)  NOT NULL UNIQUE,
    server_gb_domain   VARCHAR(32)  NOT NULL,
    server_ip          VARCHAR(64)  NOT NULL,
    server_port        INT          NOT NULL DEFAULT 5060,
    device_gb_id       VARCHAR(32)  NOT NULL,
    register_password  VARCHAR(128) NOT NULL,
    gb_version         VARCHAR(16)  NOT NULL DEFAULT '2016',
    auth_algorithm     VARCHAR(16)  NOT NULL DEFAULT 'MD5',
    sip_transport      VARCHAR(16)  NOT NULL DEFAULT 'UDP',
    charset            VARCHAR(16)  NOT NULL DEFAULT 'GB2312',
    expires            INT          NOT NULL DEFAULT 3600,
    keepalive_interval INT          NOT NULL DEFAULT 60,
    enabled            SMALLINT     NOT NULL DEFAULT 0,
    online_status      SMALLINT     NOT NULL DEFAULT 0,
    last_register_time TIMESTAMP,
    create_time        TIMESTAMP    NOT NULL,
    update_time        TIMESTAMP    NOT NULL
);

CREATE TABLE IF NOT EXISTS gb_platform_channel_rel (
    id          BIGINT       PRIMARY KEY,
    platform_id BIGINT       NOT NULL,
    group_id    BIGINT,
    device_id   VARCHAR(32)  NOT NULL,
    channel_id  VARCHAR(32)  NOT NULL,
    custom_name VARCHAR(128),
    create_time TIMESTAMP    NOT NULL,
    UNIQUE (platform_id, device_id, channel_id)
);

CREATE TABLE IF NOT EXISTS gb_catalog_group (
    id                BIGINT       PRIMARY KEY,
    tenant_id         BIGINT       NOT NULL DEFAULT 1,
    group_code        VARCHAR(32)  NOT NULL UNIQUE,
    group_name        VARCHAR(128) NOT NULL,
    parent_id         BIGINT       NOT NULL DEFAULT 0,
    parent_code       VARCHAR(32),
    business_group_id VARCHAR(32),
    sort_order        INT          NOT NULL DEFAULT 0,
    remark            VARCHAR(255),
    create_time       TIMESTAMP    NOT NULL,
    update_time       TIMESTAMP    NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_gb_catalog_parent ON gb_catalog_group (parent_id);

CREATE TABLE IF NOT EXISTS gb_catalog_channel_rel (
    id             BIGINT       PRIMARY KEY,
    tenant_id      BIGINT       NOT NULL DEFAULT 1,
    group_id       BIGINT       NOT NULL,
    device_id      VARCHAR(32)  NOT NULL,
    channel_id     VARCHAR(32)  NOT NULL,
    custom_name    VARCHAR(128),
    custom_gb_code VARCHAR(32),
    sort_order     INT          NOT NULL DEFAULT 0,
    create_time    TIMESTAMP    NOT NULL,
    UNIQUE (group_id, device_id, channel_id)
);

CREATE TABLE IF NOT EXISTS sys_user (
    id              BIGINT       PRIMARY KEY,
    tenant_id       BIGINT       NOT NULL DEFAULT 1,
    username        VARCHAR(64)  NOT NULL UNIQUE,
    password_hash   VARCHAR(128) NOT NULL,
    password_salt   VARCHAR(64)  NOT NULL,
    nickname        VARCHAR(64)  NOT NULL,
    role_code       VARCHAR(32)  NOT NULL DEFAULT 'OPERATOR',
    enabled         SMALLINT     NOT NULL DEFAULT 1,
    last_login_time TIMESTAMP,
    create_time     TIMESTAMP    NOT NULL,
    update_time     TIMESTAMP    NOT NULL
);

CREATE TABLE IF NOT EXISTS sys_audit_log (
    id             BIGINT       PRIMARY KEY,
    tenant_id      BIGINT       NOT NULL DEFAULT 1,
    username       VARCHAR(64)  NOT NULL,
    action_name    VARCHAR(128) NOT NULL,
    request_method VARCHAR(16)  NOT NULL,
    request_uri    VARCHAR(255) NOT NULL,
    client_ip      VARCHAR(64),
    detail         VARCHAR(512),
    result_status  SMALLINT     NOT NULL DEFAULT 1,
    integrity_hash VARCHAR(128) NOT NULL,
    create_time    TIMESTAMP    NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_sys_audit_time ON sys_audit_log (create_time);

CREATE TABLE IF NOT EXISTS gb_sdk_device (
    id                   BIGINT       PRIMARY KEY,
    tenant_id            BIGINT       NOT NULL DEFAULT 1,
    device_name          VARCHAR(128) NOT NULL,
    vendor_code          VARCHAR(32)  NOT NULL,
    access_mode          VARCHAR(32)  NOT NULL DEFAULT 'PROTOCOL_HTTP_RTSP',
    host_ip              VARCHAR(64)  NOT NULL,
    manage_port          INT          NOT NULL DEFAULT 80,
    rtsp_port            INT          NOT NULL DEFAULT 554,
    username             VARCHAR(64),
    password             VARCHAR(128),
    channel_count        INT          NOT NULL DEFAULT 1,
    gb_virtual_device_id VARCHAR(32),
    media_server_id      VARCHAR(64),
    ext_config           TEXT,
    online_status        SMALLINT     NOT NULL DEFAULT 0,
    last_error           VARCHAR(255),
    last_check_time      TIMESTAMP,
    create_time          TIMESTAMP    NOT NULL,
    update_time          TIMESTAMP    NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_gb_sdk_vendor ON gb_sdk_device (vendor_code, online_status);

-- v2.0 企业级扩展表 (KingbaseES / openGauss)
CREATE TABLE IF NOT EXISTS sys_tenant (
    id            BIGINT       PRIMARY KEY,
    tenant_code   VARCHAR(64)  NOT NULL UNIQUE,
    tenant_name   VARCHAR(128) NOT NULL,
    contact_name  VARCHAR(64),
    contact_phone VARCHAR(32),
    max_devices   INT          NOT NULL DEFAULT 500,
    max_streams   INT          NOT NULL DEFAULT 100,
    expire_time   TIMESTAMP,
    enabled       SMALLINT     NOT NULL DEFAULT 1,
    deleted       SMALLINT     NOT NULL DEFAULT 0,
    version       INT          NOT NULL DEFAULT 0,
    created_by    VARCHAR(64),
    updated_by    VARCHAR(64),
    create_time   TIMESTAMP    NOT NULL,
    update_time   TIMESTAMP    NOT NULL
);

CREATE TABLE IF NOT EXISTS sys_role (
    id                BIGINT       PRIMARY KEY,
    tenant_id         BIGINT       NOT NULL DEFAULT 1,
    role_code         VARCHAR(32)  NOT NULL,
    role_name         VARCHAR(64)  NOT NULL,
    data_scope        VARCHAR(32)  NOT NULL DEFAULT 'ALL',
    can_live          SMALLINT     NOT NULL DEFAULT 1,
    can_playback      SMALLINT     NOT NULL DEFAULT 1,
    can_ptz           SMALLINT     NOT NULL DEFAULT 1,
    can_download      SMALLINT     NOT NULL DEFAULT 1,
    can_manage_device SMALLINT     NOT NULL DEFAULT 0,
    can_view_audit    SMALLINT     NOT NULL DEFAULT 0,
    remark            VARCHAR(255),
    deleted           SMALLINT     NOT NULL DEFAULT 0,
    create_time       TIMESTAMP    NOT NULL,
    update_time       TIMESTAMP    NOT NULL,
    UNIQUE (tenant_id, role_code)
);

CREATE TABLE IF NOT EXISTS sys_role_catalog_rel (
    id          BIGINT    PRIMARY KEY,
    role_id     BIGINT    NOT NULL,
    group_id    BIGINT    NOT NULL,
    create_time TIMESTAMP NOT NULL,
    UNIQUE (role_id, group_id)
);

CREATE TABLE IF NOT EXISTS gb_record_plan (
    id             BIGINT       PRIMARY KEY,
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
    update_time    TIMESTAMP    NOT NULL
);

CREATE TABLE IF NOT EXISTS gb_cloud_record (
    id              BIGINT       PRIMARY KEY,
    tenant_id       BIGINT       NOT NULL DEFAULT 1,
    app             VARCHAR(32)  NOT NULL DEFAULT 'rtp',
    stream_id       VARCHAR(128) NOT NULL,
    device_id       VARCHAR(32),
    channel_id      VARCHAR(32),
    media_server_id VARCHAR(64)  NOT NULL,
    file_name       VARCHAR(255) NOT NULL,
    file_path       VARCHAR(512) NOT NULL,
    play_url        VARCHAR(512),
    file_size       BIGINT       NOT NULL DEFAULT 0,
    duration_ms     BIGINT       NOT NULL DEFAULT 0,
    start_time      TIMESTAMP    NOT NULL,
    end_time        TIMESTAMP    NOT NULL,
    record_source   VARCHAR(32)  NOT NULL DEFAULT 'PLAN',
    sm3_hash        VARCHAR(128),
    create_time     TIMESTAMP    NOT NULL
);

CREATE TABLE IF NOT EXISTS gb_vqd_task_log (
    id               BIGINT        PRIMARY KEY,
    tenant_id        BIGINT        NOT NULL DEFAULT 1,
    device_id        VARCHAR(32)   NOT NULL,
    channel_id       VARCHAR(32)   NOT NULL,
    channel_name     VARCHAR(128),
    online_ok        SMALLINT      NOT NULL DEFAULT 0,
    diagnosis_status VARCHAR(32)   NOT NULL,
    image_score      INT           NOT NULL DEFAULT 0,
    brightness_avg   DECIMAL(6,2),
    sharpness_score  DECIMAL(8,2),
    diagnosis_detail VARCHAR(512),
    checked_time     TIMESTAMP     NOT NULL
);

CREATE TABLE IF NOT EXISTS sys_open_app (
    id          BIGINT       PRIMARY KEY,
    tenant_id   BIGINT       NOT NULL DEFAULT 1,
    app_name    VARCHAR(128) NOT NULL,
    app_key     VARCHAR(64)  NOT NULL UNIQUE,
    app_secret  VARCHAR(128) NOT NULL,
    allowed_ips VARCHAR(255),
    webhook_url VARCHAR(512),
    enabled     SMALLINT     NOT NULL DEFAULT 1,
    expire_time TIMESTAMP,
    deleted     SMALLINT     NOT NULL DEFAULT 0,
    create_time TIMESTAMP    NOT NULL,
    update_time TIMESTAMP    NOT NULL
);

CREATE TABLE IF NOT EXISTS sys_license (
    id                  BIGINT       PRIMARY KEY,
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
    update_time         TIMESTAMP    NOT NULL
);

-- v3.0 五域持久化配置中心表 (KingbaseES / openGauss)
CREATE TABLE IF NOT EXISTS sys_config (
    id           BIGINT       PRIMARY KEY,
    config_group VARCHAR(32)  NOT NULL,
    config_key   VARCHAR(64)  NOT NULL,
    config_value VARCHAR(512),
    value_type   VARCHAR(16)  NOT NULL DEFAULT 'STRING',
    label        VARCHAR(128) NOT NULL,
    description  VARCHAR(255),
    restart_req  SMALLINT     NOT NULL DEFAULT 0,
    sort_order   INT          NOT NULL DEFAULT 0,
    updated_by   VARCHAR(64),
    update_time  TIMESTAMP    NOT NULL,
    UNIQUE (config_group, config_key)
);
