-- =============================================================================
-- v4.0 商业化增强升级脚本 (达梦 DM8 / 人大金仓 KingbaseES 兼容版)
-- =============================================================================

CREATE TABLE gb_tv_wall (
    id              BIGINT       NOT NULL PRIMARY KEY,
    tenant_id       BIGINT       DEFAULT 1 NOT NULL,
    wall_name       VARCHAR(128) NOT NULL,
    wall_code       VARCHAR(64)  NOT NULL UNIQUE,
    wall_type       VARCHAR(32)  DEFAULT 'WEB_WALL' NOT NULL,
    rows_count      INT          DEFAULT 2 NOT NULL,
    cols_count      INT          DEFAULT 2 NOT NULL,
    screen_token    VARCHAR(64)  NOT NULL,
    layout_json     CLOB,
    active_scene_id BIGINT,
    remark          VARCHAR(255),
    create_time     TIMESTAMP    NOT NULL,
    update_time     TIMESTAMP    NOT NULL
);

CREATE TABLE gb_tv_wall_scene (
    id              BIGINT       NOT NULL PRIMARY KEY,
    tenant_id       BIGINT       DEFAULT 1 NOT NULL,
    wall_id         BIGINT       NOT NULL,
    scene_name      VARCHAR(128) NOT NULL,
    layout_json     CLOB,
    patrol_interval INT          DEFAULT 30 NOT NULL,
    is_default      SMALLINT     DEFAULT 0 NOT NULL,
    create_time     TIMESTAMP    NOT NULL,
    update_time     TIMESTAMP    NOT NULL
);

CREATE TABLE gb_decoder_device (
    id              BIGINT       NOT NULL PRIMARY KEY,
    tenant_id       BIGINT       DEFAULT 1 NOT NULL,
    decoder_name    VARCHAR(128) NOT NULL,
    vendor_code     VARCHAR(32)  DEFAULT 'GB28181_DECODER' NOT NULL,
    host_ip         VARCHAR(64)  NOT NULL,
    manage_port     INT          DEFAULT 80 NOT NULL,
    username        VARCHAR(64),
    password        VARCHAR(128),
    output_channels INT          DEFAULT 4 NOT NULL,
    gb_device_id    VARCHAR(32),
    online_status   SMALLINT     DEFAULT 0 NOT NULL,
    ext_config      VARCHAR(512),
    last_error      VARCHAR(255),
    create_time     TIMESTAMP    NOT NULL,
    update_time     TIMESTAMP    NOT NULL
);

CREATE TABLE gb_preview_preset (
    id           BIGINT       NOT NULL PRIMARY KEY,
    tenant_id    BIGINT       DEFAULT 1 NOT NULL,
    preset_type  VARCHAR(32)  NOT NULL,
    preset_name  VARCHAR(128) NOT NULL,
    device_id    VARCHAR(32),
    channel_id   VARCHAR(32),
    preset_index INT,
    owner_user   VARCHAR(64)  NOT NULL,
    is_shared    SMALLINT     DEFAULT 1 NOT NULL,
    payload_json CLOB,
    create_time  TIMESTAMP    NOT NULL,
    update_time  TIMESTAMP    NOT NULL
);

CREATE TABLE gb_map_layer (
    id          BIGINT        NOT NULL PRIMARY KEY,
    tenant_id   BIGINT        DEFAULT 1 NOT NULL,
    layer_name  VARCHAR(128)  NOT NULL,
    layer_type  VARCHAR(32)   DEFAULT 'GIS_OFFLINE' NOT NULL,
    tile_url    VARCHAR(512),
    image_url   VARCHAR(512),
    center_lng  DECIMAL(10,6) DEFAULT 116.397428,
    center_lat  DECIMAL(10,6) DEFAULT 39.909230,
    zoom_level  INT           DEFAULT 15 NOT NULL,
    sort_order  INT           DEFAULT 0 NOT NULL,
    create_time TIMESTAMP     NOT NULL,
    update_time TIMESTAMP     NOT NULL
);

CREATE TABLE gb_map_marker (
    id          BIGINT        NOT NULL PRIMARY KEY,
    tenant_id   BIGINT        DEFAULT 1 NOT NULL,
    layer_id    BIGINT        NOT NULL,
    device_id   VARCHAR(32)   NOT NULL,
    channel_id  VARCHAR(32)   NOT NULL,
    marker_name VARCHAR(128)  NOT NULL,
    lng         DECIMAL(10,6),
    lat         DECIMAL(10,6),
    pos_x       DECIMAL(6,2),
    pos_y       DECIMAL(6,2),
    azimuth     INT           DEFAULT 0 NOT NULL,
    fov         INT           DEFAULT 60 NOT NULL,
    create_time TIMESTAMP     NOT NULL,
    update_time TIMESTAMP     NOT NULL
);

CREATE TABLE gb_mobile_position (
    id          BIGINT        NOT NULL PRIMARY KEY,
    tenant_id   BIGINT        DEFAULT 1 NOT NULL,
    device_id   VARCHAR(32)   NOT NULL,
    channel_id  VARCHAR(32),
    longitude   DECIMAL(10,6) NOT NULL,
    latitude    DECIMAL(10,6) NOT NULL,
    speed       DECIMAL(8,2),
    direction   DECIMAL(8,2),
    altitude    DECIMAL(8,2),
    report_time TIMESTAMP     NOT NULL,
    create_time TIMESTAMP     NOT NULL
);

ALTER TABLE gb_alarm_record ADD handle_status SMALLINT DEFAULT 0 NOT NULL;
ALTER TABLE gb_alarm_record ADD handler_name VARCHAR(64);
ALTER TABLE gb_alarm_record ADD handle_time TIMESTAMP;
ALTER TABLE gb_alarm_record ADD handle_remark VARCHAR(255);
ALTER TABLE gb_alarm_record ADD linked_record_url VARCHAR(512);

CREATE TABLE gb_alarm_rule (
    id                BIGINT       NOT NULL PRIMARY KEY,
    tenant_id         BIGINT       DEFAULT 1 NOT NULL,
    rule_name         VARCHAR(128) NOT NULL,
    device_id         VARCHAR(32),
    channel_id        VARCHAR(32),
    min_priority      INT          DEFAULT 4 NOT NULL,
    alarm_method      INT,
    auto_cloud_record SMALLINT     DEFAULT 1 NOT NULL,
    auto_snapshot     SMALLINT     DEFAULT 0 NOT NULL,
    auto_ptz_preset   INT,
    auto_tvwall_code  VARCHAR(64),
    webhook_url       VARCHAR(512),
    enabled           SMALLINT     DEFAULT 1 NOT NULL,
    create_time       TIMESTAMP    NOT NULL,
    update_time       TIMESTAMP    NOT NULL
);
