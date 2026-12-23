-- =============================================================================
-- GB/T 28181 (2016/2022) 国标视频平台信创迁移脚本 - 达梦 DM8
-- 业务代码零改动：与 MySQL 保持完全一致的表名、小写字段名与雪花 BIGINT 主键
-- =============================================================================

CREATE TABLE gb_device (
    id                 BIGINT       NOT NULL,
    tenant_id          BIGINT       DEFAULT 1 NOT NULL,
    device_id          VARCHAR(32)  NOT NULL,
    device_name        VARCHAR(128),
    device_type        VARCHAR(32)  DEFAULT 'IPC' NOT NULL,
    manufacturer       VARCHAR(64),
    model              VARCHAR(64),
    firmware           VARCHAR(64),
    gb_version         VARCHAR(16)  DEFAULT '2016' NOT NULL,
    auth_algorithm     VARCHAR(16)  DEFAULT 'MD5'  NOT NULL,
    register_password  VARCHAR(128),
    sip_transport      VARCHAR(16)  DEFAULT 'UDP'  NOT NULL,
    stream_mode        VARCHAR(32)  DEFAULT 'TCP_PASSIVE' NOT NULL,
    charset            VARCHAR(16)  DEFAULT 'GB2312' NOT NULL,
    remote_ip          VARCHAR(64),
    remote_port        INT,
    expires            INT          DEFAULT 3600 NOT NULL,
    subscribe_cycle    INT          DEFAULT 0 NOT NULL,
    online_status      SMALLINT     DEFAULT 0 NOT NULL,
    media_server_id    VARCHAR(64),
    register_time      TIMESTAMP,
    keepalive_time     TIMESTAMP,
    create_time        TIMESTAMP    NOT NULL,
    update_time        TIMESTAMP    NOT NULL,
    CONSTRAINT pk_gb_device PRIMARY KEY (id),
    CONSTRAINT uk_gb_device_device_id UNIQUE (device_id)
);
CREATE INDEX idx_gb_device_online ON gb_device (online_status, keepalive_time);

CREATE TABLE gb_device_channel (
    id                 BIGINT        NOT NULL,
    tenant_id          BIGINT        DEFAULT 1 NOT NULL,
    device_id          VARCHAR(32)   NOT NULL,
    channel_id         VARCHAR(32)   NOT NULL,
    channel_name       VARCHAR(128),
    manufacturer       VARCHAR(64),
    model              VARCHAR(64),
    civil_code         VARCHAR(32),
    address            VARCHAR(255),
    parent_id          VARCHAR(32),
    ptz_type           SMALLINT      DEFAULT 3,
    online_status      SMALLINT      DEFAULT 0 NOT NULL,
    longitude          DECIMAL(10,6),
    latitude           DECIMAL(10,6),
    has_audio          SMALLINT      DEFAULT 1 NOT NULL,
    stream_number_list VARCHAR(64),
    ext_attrs          CLOB,
    create_time        TIMESTAMP     NOT NULL,
    update_time        TIMESTAMP     NOT NULL,
    CONSTRAINT pk_gb_device_channel PRIMARY KEY (id),
    CONSTRAINT uk_gb_channel_dev_ch UNIQUE (device_id, channel_id)
);
CREATE INDEX idx_gb_channel_parent ON gb_device_channel (parent_id);

CREATE TABLE gb_media_server (
    id                  BIGINT       NOT NULL,
    server_id           VARCHAR(64)  NOT NULL,
    api_ip              VARCHAR(64)  NOT NULL,
    sdp_ip              VARCHAR(64)  NOT NULL,
    stream_ip           VARCHAR(128) NOT NULL,
    http_port           INT          DEFAULT 8080 NOT NULL,
    https_port          INT          DEFAULT 8443,
    rtmp_port           INT          DEFAULT 1935,
    rtsp_port           INT          DEFAULT 554,
    rtp_multi_port      SMALLINT     DEFAULT 1 NOT NULL,
    rtp_single_port     INT          DEFAULT 10000 NOT NULL,
    rtp_port_range      VARCHAR(32)  DEFAULT '30000-30500' NOT NULL,
    api_secret          VARCHAR(128) NOT NULL,
    weight              INT          DEFAULT 100 NOT NULL,
    online_status       SMALLINT     DEFAULT 1 NOT NULL,
    last_keepalive_time TIMESTAMP,
    create_time         TIMESTAMP    NOT NULL,
    update_time         TIMESTAMP    NOT NULL,
    CONSTRAINT pk_gb_media_server PRIMARY KEY (id),
    CONSTRAINT uk_gb_media_server_id UNIQUE (server_id)
);

CREATE TABLE gb_alarm_record (
    id             BIGINT       NOT NULL,
    tenant_id      BIGINT       DEFAULT 1 NOT NULL,
    device_id      VARCHAR(32)  NOT NULL,
    channel_id     VARCHAR(32),
    alarm_priority SMALLINT     DEFAULT 4 NOT NULL,
    alarm_method   SMALLINT     DEFAULT 2 NOT NULL,
    alarm_desc     VARCHAR(512),
    alarm_time     TIMESTAMP    NOT NULL,
    snap_url       VARCHAR(512),
    create_time    TIMESTAMP    NOT NULL,
    CONSTRAINT pk_gb_alarm_record PRIMARY KEY (id)
);
CREATE INDEX idx_gb_alarm_dev_time ON gb_alarm_record (device_id, alarm_time);

CREATE TABLE gb_parent_platform (
    id                 BIGINT       NOT NULL,
    tenant_id          BIGINT       DEFAULT 1 NOT NULL,
    platform_name      VARCHAR(128) NOT NULL,
    server_gb_id       VARCHAR(32)  NOT NULL,
    server_gb_domain   VARCHAR(32)  NOT NULL,
    server_ip          VARCHAR(64)  NOT NULL,
    server_port        INT          DEFAULT 5060 NOT NULL,
    device_gb_id       VARCHAR(32)  NOT NULL,
    register_password  VARCHAR(128) NOT NULL,
    gb_version         VARCHAR(16)  DEFAULT '2016' NOT NULL,
    auth_algorithm     VARCHAR(16)  DEFAULT 'MD5' NOT NULL,
    sip_transport      VARCHAR(16)  DEFAULT 'UDP' NOT NULL,
    charset            VARCHAR(16)  DEFAULT 'GB2312' NOT NULL,
    expires            INT          DEFAULT 3600 NOT NULL,
    keepalive_interval INT          DEFAULT 60 NOT NULL,
    enabled            SMALLINT     DEFAULT 0 NOT NULL,
    online_status      SMALLINT     DEFAULT 0 NOT NULL,
    last_register_time TIMESTAMP,
    create_time        TIMESTAMP    NOT NULL,
    update_time        TIMESTAMP    NOT NULL,
    CONSTRAINT pk_gb_parent_platform PRIMARY KEY (id),
    CONSTRAINT uk_gb_parent_server_id UNIQUE (server_gb_id)
);

CREATE TABLE gb_platform_channel_rel (
    id          BIGINT       NOT NULL,
    platform_id BIGINT       NOT NULL,
    group_id    BIGINT,
    device_id   VARCHAR(32)  NOT NULL,
    channel_id  VARCHAR(32)  NOT NULL,
    custom_name VARCHAR(128),
    create_time TIMESTAMP    NOT NULL,
    CONSTRAINT pk_gb_plat_ch_rel PRIMARY KEY (id),
    CONSTRAINT uk_gb_plat_ch UNIQUE (platform_id, device_id, channel_id)
);

CREATE TABLE gb_catalog_group (
    id                BIGINT       NOT NULL,
    tenant_id         BIGINT       DEFAULT 1 NOT NULL,
    group_code        VARCHAR(32)  NOT NULL,
    group_name        VARCHAR(128) NOT NULL,
    parent_id         BIGINT       DEFAULT 0 NOT NULL,
    parent_code       VARCHAR(32),
    business_group_id VARCHAR(32),
    sort_order        INT          DEFAULT 0 NOT NULL,
    remark            VARCHAR(255),
    create_time       TIMESTAMP    NOT NULL,
    update_time       TIMESTAMP    NOT NULL,
    CONSTRAINT pk_gb_catalog_group PRIMARY KEY (id),
    CONSTRAINT uk_gb_catalog_group_code UNIQUE (group_code)
);
CREATE INDEX idx_gb_catalog_parent ON gb_catalog_group (parent_id);

CREATE TABLE gb_catalog_channel_rel (
    id             BIGINT       NOT NULL,
    tenant_id      BIGINT       DEFAULT 1 NOT NULL,
    group_id       BIGINT       NOT NULL,
    device_id      VARCHAR(32)  NOT NULL,
    channel_id     VARCHAR(32)  NOT NULL,
    custom_name    VARCHAR(128),
    custom_gb_code VARCHAR(32),
    sort_order     INT          DEFAULT 0 NOT NULL,
    create_time    TIMESTAMP    NOT NULL,
    CONSTRAINT pk_gb_cat_ch_rel PRIMARY KEY (id),
    CONSTRAINT uk_gb_cat_ch_rel UNIQUE (group_id, device_id, channel_id)
);

CREATE TABLE sys_user (
    id              BIGINT       NOT NULL,
    tenant_id       BIGINT       DEFAULT 1 NOT NULL,
    username        VARCHAR(64)  NOT NULL,
    password_hash   VARCHAR(128) NOT NULL,
    password_salt   VARCHAR(64)  NOT NULL,
    nickname        VARCHAR(64)  NOT NULL,
    role_code       VARCHAR(32)  DEFAULT 'OPERATOR' NOT NULL,
    enabled         SMALLINT     DEFAULT 1 NOT NULL,
    last_login_time TIMESTAMP,
    create_time     TIMESTAMP    NOT NULL,
    update_time     TIMESTAMP    NOT NULL,
    CONSTRAINT pk_sys_user PRIMARY KEY (id),
    CONSTRAINT uk_sys_user_username UNIQUE (username)
);

CREATE TABLE sys_audit_log (
    id             BIGINT       NOT NULL,
    tenant_id      BIGINT       DEFAULT 1 NOT NULL,
    username       VARCHAR(64)  NOT NULL,
    action_name    VARCHAR(128) NOT NULL,
    request_method VARCHAR(16)  NOT NULL,
    request_uri    VARCHAR(255) NOT NULL,
    client_ip      VARCHAR(64),
    detail         VARCHAR(512),
    result_status  SMALLINT     DEFAULT 1 NOT NULL,
    integrity_hash VARCHAR(128) NOT NULL,
    create_time    TIMESTAMP    NOT NULL,
    CONSTRAINT pk_sys_audit_log PRIMARY KEY (id)
);
CREATE INDEX idx_sys_audit_time ON sys_audit_log (create_time);

CREATE TABLE gb_sdk_device (
    id                   BIGINT       NOT NULL,
    tenant_id            BIGINT       DEFAULT 1 NOT NULL,
    device_name          VARCHAR(128) NOT NULL,
    vendor_code          VARCHAR(32)  NOT NULL,
    access_mode          VARCHAR(32)  DEFAULT 'PROTOCOL_HTTP_RTSP' NOT NULL,
    host_ip              VARCHAR(64)  NOT NULL,
    manage_port          INT          DEFAULT 80 NOT NULL,
    rtsp_port            INT          DEFAULT 554 NOT NULL,
    username             VARCHAR(64),
    password             VARCHAR(128),
    channel_count        INT          DEFAULT 1 NOT NULL,
    gb_virtual_device_id VARCHAR(32),
    media_server_id      VARCHAR(64),
    ext_config           CLOB,
    online_status        SMALLINT     DEFAULT 0 NOT NULL,
    last_error           VARCHAR(255),
    last_check_time      TIMESTAMP,
    create_time          TIMESTAMP    NOT NULL,
    update_time          TIMESTAMP    NOT NULL,
    CONSTRAINT pk_gb_sdk_device PRIMARY KEY (id)
);
CREATE INDEX idx_gb_sdk_vendor ON gb_sdk_device (vendor_code, online_status);

-- v2.0 企业级扩展表 (DM8)
CREATE TABLE sys_tenant (
    id            BIGINT       NOT NULL,
    tenant_code   VARCHAR(64)  NOT NULL,
    tenant_name   VARCHAR(128) NOT NULL,
    contact_name  VARCHAR(64),
    contact_phone VARCHAR(32),
    max_devices   INT          DEFAULT 500 NOT NULL,
    max_streams   INT          DEFAULT 100 NOT NULL,
    expire_time   TIMESTAMP,
    enabled       SMALLINT     DEFAULT 1 NOT NULL,
    deleted       SMALLINT     DEFAULT 0 NOT NULL,
    version       INT          DEFAULT 0 NOT NULL,
    created_by    VARCHAR(64),
    updated_by    VARCHAR(64),
    create_time   TIMESTAMP    NOT NULL,
    update_time   TIMESTAMP    NOT NULL,
    CONSTRAINT pk_sys_tenant PRIMARY KEY (id),
    CONSTRAINT uk_sys_tenant_code UNIQUE (tenant_code)
);

CREATE TABLE sys_role (
    id                BIGINT       NOT NULL,
    tenant_id         BIGINT       DEFAULT 1 NOT NULL,
    role_code         VARCHAR(32)  NOT NULL,
    role_name         VARCHAR(64)  NOT NULL,
    data_scope        VARCHAR(32)  DEFAULT 'ALL' NOT NULL,
    can_live          SMALLINT     DEFAULT 1 NOT NULL,
    can_playback      SMALLINT     DEFAULT 1 NOT NULL,
    can_ptz           SMALLINT     DEFAULT 1 NOT NULL,
    can_download      SMALLINT     DEFAULT 1 NOT NULL,
    can_manage_device SMALLINT     DEFAULT 0 NOT NULL,
    can_view_audit    SMALLINT     DEFAULT 0 NOT NULL,
    remark            VARCHAR(255),
    deleted           SMALLINT     DEFAULT 0 NOT NULL,
    create_time       TIMESTAMP    NOT NULL,
    update_time       TIMESTAMP    NOT NULL,
    CONSTRAINT pk_sys_role PRIMARY KEY (id),
    CONSTRAINT uk_sys_role_tenant_code UNIQUE (tenant_id, role_code)
);

CREATE TABLE sys_role_catalog_rel (
    id          BIGINT    NOT NULL,
    role_id     BIGINT    NOT NULL,
    group_id    BIGINT    NOT NULL,
    create_time TIMESTAMP NOT NULL,
    CONSTRAINT pk_sys_role_cat_rel PRIMARY KEY (id),
    CONSTRAINT uk_sys_role_cat UNIQUE (role_id, group_id)
);

CREATE TABLE gb_record_plan (
    id             BIGINT       NOT NULL,
    tenant_id      BIGINT       DEFAULT 1 NOT NULL,
    plan_name      VARCHAR(128) NOT NULL,
    device_id      VARCHAR(32)  NOT NULL,
    channel_id     VARCHAR(32)  NOT NULL,
    plan_type      VARCHAR(32)  DEFAULT 'ALL_DAY' NOT NULL,
    retention_days INT          DEFAULT 30 NOT NULL,
    slice_seconds  INT          DEFAULT 300 NOT NULL,
    enabled        SMALLINT     DEFAULT 1 NOT NULL,
    deleted        SMALLINT     DEFAULT 0 NOT NULL,
    create_time    TIMESTAMP    NOT NULL,
    update_time    TIMESTAMP    NOT NULL,
    CONSTRAINT pk_gb_record_plan PRIMARY KEY (id)
);

CREATE TABLE gb_cloud_record (
    id              BIGINT       NOT NULL,
    tenant_id       BIGINT       DEFAULT 1 NOT NULL,
    app             VARCHAR(32)  DEFAULT 'rtp' NOT NULL,
    stream_id       VARCHAR(128) NOT NULL,
    device_id       VARCHAR(32),
    channel_id      VARCHAR(32),
    media_server_id VARCHAR(64)  NOT NULL,
    file_name       VARCHAR(255) NOT NULL,
    file_path       VARCHAR(512) NOT NULL,
    play_url        VARCHAR(512),
    file_size       BIGINT       DEFAULT 0 NOT NULL,
    duration_ms     BIGINT       DEFAULT 0 NOT NULL,
    start_time      TIMESTAMP    NOT NULL,
    end_time        TIMESTAMP    NOT NULL,
    record_source   VARCHAR(32)  DEFAULT 'PLAN' NOT NULL,
    sm3_hash        VARCHAR(128),
    create_time     TIMESTAMP    NOT NULL,
    CONSTRAINT pk_gb_cloud_record PRIMARY KEY (id)
);

CREATE TABLE gb_vqd_task_log (
    id               BIGINT        NOT NULL,
    tenant_id        BIGINT        DEFAULT 1 NOT NULL,
    device_id        VARCHAR(32)   NOT NULL,
    channel_id       VARCHAR(32)   NOT NULL,
    channel_name     VARCHAR(128),
    online_ok        SMALLINT      DEFAULT 0 NOT NULL,
    diagnosis_status VARCHAR(32)   NOT NULL,
    image_score      INT           DEFAULT 0 NOT NULL,
    brightness_avg   DECIMAL(6,2),
    sharpness_score  DECIMAL(8,2),
    diagnosis_detail VARCHAR(512),
    checked_time     TIMESTAMP     NOT NULL,
    CONSTRAINT pk_gb_vqd_task_log PRIMARY KEY (id)
);

CREATE TABLE sys_open_app (
    id          BIGINT       NOT NULL,
    tenant_id   BIGINT       DEFAULT 1 NOT NULL,
    app_name    VARCHAR(128) NOT NULL,
    app_key     VARCHAR(64)  NOT NULL,
    app_secret  VARCHAR(128) NOT NULL,
    allowed_ips VARCHAR(255),
    webhook_url VARCHAR(512),
    enabled     SMALLINT     DEFAULT 1 NOT NULL,
    expire_time TIMESTAMP,
    deleted     SMALLINT     DEFAULT 0 NOT NULL,
    create_time TIMESTAMP    NOT NULL,
    update_time TIMESTAMP    NOT NULL,
    CONSTRAINT pk_sys_open_app PRIMARY KEY (id),
    CONSTRAINT uk_sys_open_app_key UNIQUE (app_key)
);

CREATE TABLE sys_license (
    id                  BIGINT       NOT NULL,
    customer_name       VARCHAR(128) NOT NULL,
    machine_fingerprint VARCHAR(64)  NOT NULL,
    max_channels        INT          DEFAULT 500 NOT NULL,
    max_streams         INT          DEFAULT 100 NOT NULL,
    enabled_modules     VARCHAR(255) NOT NULL,
    issue_time          TIMESTAMP    NOT NULL,
    expire_time         TIMESTAMP    NOT NULL,
    sm2_public_key      VARCHAR(255) NOT NULL,
    sm2_signature       CLOB         NOT NULL,
    raw_payload         CLOB         NOT NULL,
    create_time         TIMESTAMP    NOT NULL,
    update_time         TIMESTAMP    NOT NULL,
    CONSTRAINT pk_sys_license PRIMARY KEY (id)
);

-- v3.0 五域持久化配置中心表 (DM8)
CREATE TABLE sys_config (
    id           BIGINT       NOT NULL,
    config_group VARCHAR(32)  NOT NULL,
    config_key   VARCHAR(64)  NOT NULL,
    config_value VARCHAR(512),
    value_type   VARCHAR(16)  DEFAULT 'STRING' NOT NULL,
    label        VARCHAR(128) NOT NULL,
    description  VARCHAR(255),
    restart_req  SMALLINT     DEFAULT 0 NOT NULL,
    sort_order   INT          DEFAULT 0 NOT NULL,
    updated_by   VARCHAR(64),
    update_time  TIMESTAMP    NOT NULL,
    CONSTRAINT pk_sys_config PRIMARY KEY (id),
    CONSTRAINT uk_sys_config_key UNIQUE (config_group, config_key)
);
