-- =============================================================================
-- v4.0 商业化增强升级脚本 (MySQL 8.0)
-- 升级内容：
--   1. 电视墙（软墙双屏协同 + 硬解码器 SPI 上墙）及场景预案表
--   2. 视图预案 / 定时轮巡 / 预置位名称持久化表
--   3. 离线 GIS / 室内平面图图层、点位标注与 MobilePosition 轨迹表
--   4. 告警处置闭环字段扩展 + 告警联动规则引擎表
-- =============================================================================

USE gb28181_platform;

-- 1. 电视墙配置表
CREATE TABLE IF NOT EXISTS gb_tv_wall (
    id              BIGINT       NOT NULL COMMENT '雪花主键',
    tenant_id       BIGINT       NOT NULL DEFAULT 1 COMMENT '租户ID',
    wall_name       VARCHAR(128) NOT NULL COMMENT '电视墙名称',
    wall_code       VARCHAR(64)  NOT NULL COMMENT '电视墙唯一编码(用于WebSocket房间与投屏URL)',
    wall_type       VARCHAR(32)  NOT NULL DEFAULT 'WEB_WALL' COMMENT 'WEB_WALL(软电视墙)/HARDWARE_DECODER(硬解码器墙)',
    rows_count      INT          NOT NULL DEFAULT 2 COMMENT '物理屏行数',
    cols_count      INT          NOT NULL DEFAULT 2 COMMENT '物理屏列数',
    screen_token    VARCHAR(64)  NOT NULL COMMENT '大屏展示端免登录访问口令',
    layout_json     LONGTEXT     NULL     COMMENT '当前各屏幕窗口布局与上墙通道JSON',
    active_scene_id BIGINT       NULL     COMMENT '当前激活的场景预案ID',
    remark          VARCHAR(255) NULL     COMMENT '备注',
    create_time     TIMESTAMP    NOT NULL COMMENT '创建时间',
    update_time     TIMESTAMP    NOT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_tv_wall_code (wall_code),
    INDEX idx_tv_wall_tenant (tenant_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='电视墙配置表';

-- 2. 电视墙场景预案表
CREATE TABLE IF NOT EXISTS gb_tv_wall_scene (
    id              BIGINT       NOT NULL COMMENT '雪花主键',
    tenant_id       BIGINT       NOT NULL DEFAULT 1 COMMENT '租户ID',
    wall_id         BIGINT       NOT NULL COMMENT '所属电视墙ID',
    scene_name      VARCHAR(128) NOT NULL COMMENT '场景预案名称',
    layout_json     LONGTEXT     NULL     COMMENT '场景窗口通道布局JSON',
    patrol_interval INT          NOT NULL DEFAULT 30 COMMENT '轮巡切换秒数',
    is_default      TINYINT      NOT NULL DEFAULT 0 COMMENT '是否默认场景',
    create_time     TIMESTAMP    NOT NULL COMMENT '创建时间',
    update_time     TIMESTAMP    NOT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    INDEX idx_wall_scene_wall (tenant_id, wall_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='电视墙场景预案表';

-- 3. 硬件解码器设备表
CREATE TABLE IF NOT EXISTS gb_decoder_device (
    id              BIGINT       NOT NULL COMMENT '雪花主键',
    tenant_id       BIGINT       NOT NULL DEFAULT 1 COMMENT '租户ID',
    decoder_name    VARCHAR(128) NOT NULL COMMENT '解码器名称',
    vendor_code     VARCHAR(32)  NOT NULL DEFAULT 'GB28181_DECODER' COMMENT '驱动编码: GB28181_DECODER/HIKVISION/DAHUA/UNIVIEW',
    host_ip         VARCHAR(64)  NOT NULL COMMENT '解码器IP地址',
    manage_port     INT          NOT NULL DEFAULT 80 COMMENT '管理端口',
    username        VARCHAR(64)  NULL     COMMENT '账号',
    password        VARCHAR(128) NULL     COMMENT '密码',
    output_channels INT          NOT NULL DEFAULT 4 COMMENT '物理HDMI/BNC输出口数量',
    gb_device_id    VARCHAR(32)  NULL     COMMENT '国标解码器ID(可选)',
    online_status   TINYINT      NOT NULL DEFAULT 0 COMMENT '在线状态: 0离线/1在线',
    ext_config      VARCHAR(512) NULL     COMMENT '厂商扩展配置JSON',
    last_error      VARCHAR(255) NULL     COMMENT '最近错误说明',
    create_time     TIMESTAMP    NOT NULL COMMENT '创建时间',
    update_time     TIMESTAMP    NOT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    INDEX idx_decoder_tenant (tenant_id, vendor_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='硬件解码器设备表';

-- 4. 实时预览持久化预案表（视图收藏 / 定时轮巡 / 预置位命名）
CREATE TABLE IF NOT EXISTS gb_preview_preset (
    id           BIGINT       NOT NULL COMMENT '雪花主键',
    tenant_id    BIGINT       NOT NULL DEFAULT 1 COMMENT '租户ID',
    preset_type  VARCHAR(32)  NOT NULL COMMENT 'VIEW_LAYOUT / PATROL_PLAN / PTZ_PRESET',
    preset_name  VARCHAR(128) NOT NULL COMMENT '名称',
    device_id    VARCHAR(32)  NULL     COMMENT '关联设备ID(预置位用)',
    channel_id   VARCHAR(32)  NULL     COMMENT '关联通道ID(预置位用)',
    preset_index INT          NULL     COMMENT '预置位编号 1~255',
    owner_user   VARCHAR(64)  NOT NULL COMMENT '创建人用户名',
    is_shared    TINYINT      NOT NULL DEFAULT 1 COMMENT '0个人私有 / 1租户公共共享',
    payload_json LONGTEXT     NULL     COMMENT '配置JSON',
    create_time  TIMESTAMP    NOT NULL COMMENT '创建时间',
    update_time  TIMESTAMP    NOT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    INDEX idx_preview_preset_q (tenant_id, preset_type, device_id, channel_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='实时预览视图预案/轮巡/预置位持久化表';

-- 5. 离线 GIS / 室内平面图图层表
CREATE TABLE IF NOT EXISTS gb_map_layer (
    id          BIGINT        NOT NULL COMMENT '雪花主键',
    tenant_id   BIGINT        NOT NULL DEFAULT 1 COMMENT '租户ID',
    layer_name  VARCHAR(128)  NOT NULL COMMENT '图层名称',
    layer_type  VARCHAR(32)   NOT NULL DEFAULT 'GIS_OFFLINE' COMMENT 'GIS_OFFLINE(离线瓦片) / FLOOR_PLAN(楼层平面图)',
    tile_url    VARCHAR(512)  NULL     COMMENT '离线瓦片URL模板，如 /tiles/{z}/{x}/{y}.png',
    image_url   VARCHAR(512)  NULL     COMMENT '室内平面图底图URL',
    center_lng  DECIMAL(10,6) NULL     DEFAULT 116.397428 COMMENT '中心经度',
    center_lat  DECIMAL(10,6) NULL     DEFAULT 39.909230  COMMENT '中心纬度',
    zoom_level  INT           NOT NULL DEFAULT 15 COMMENT '默认缩放级别',
    sort_order  INT           NOT NULL DEFAULT 0 COMMENT '排序号',
    create_time TIMESTAMP     NOT NULL COMMENT '创建时间',
    update_time TIMESTAMP     NOT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    INDEX idx_map_layer_tenant (tenant_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='离线GIS与楼层平面图图层表';

-- 6. 地图/平面图点位标注表
CREATE TABLE IF NOT EXISTS gb_map_marker (
    id          BIGINT        NOT NULL COMMENT '雪花主键',
    tenant_id   BIGINT        NOT NULL DEFAULT 1 COMMENT '租户ID',
    layer_id    BIGINT        NOT NULL COMMENT '所属图层ID',
    device_id   VARCHAR(32)   NOT NULL COMMENT '设备ID',
    channel_id  VARCHAR(32)   NOT NULL COMMENT '通道ID',
    marker_name VARCHAR(128)  NOT NULL COMMENT '点位展示名称',
    lng         DECIMAL(10,6) NULL     COMMENT '经度(GIS图层用)',
    lat         DECIMAL(10,6) NULL     COMMENT '纬度(GIS图层用)',
    pos_x       DECIMAL(6,2)  NULL     COMMENT '平面图横坐标百分比 0~100',
    pos_y       DECIMAL(6,2)  NULL     COMMENT '平面图纵坐标百分比 0~100',
    azimuth     INT           NOT NULL DEFAULT 0 COMMENT '朝向方位角 0~359',
    fov         INT           NOT NULL DEFAULT 60 COMMENT '可视域张角(度)',
    create_time TIMESTAMP     NOT NULL COMMENT '创建时间',
    update_time TIMESTAMP     NOT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    INDEX idx_map_marker_layer (tenant_id, layer_id),
    INDEX idx_map_marker_ch (tenant_id, device_id, channel_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='地图/平面图点位标注表';

-- 7. 国标 MobilePosition 移动位置轨迹表
CREATE TABLE IF NOT EXISTS gb_mobile_position (
    id          BIGINT        NOT NULL COMMENT '雪花主键',
    tenant_id   BIGINT        NOT NULL DEFAULT 1 COMMENT '租户ID',
    device_id   VARCHAR(32)   NOT NULL COMMENT '设备ID',
    channel_id  VARCHAR(32)   NULL     COMMENT '通道ID',
    longitude   DECIMAL(10,6) NOT NULL COMMENT '经度',
    latitude    DECIMAL(10,6) NOT NULL COMMENT '纬度',
    speed       DECIMAL(8,2)  NULL     COMMENT '速度(km/h)',
    direction   DECIMAL(8,2)  NULL     COMMENT '方向角',
    altitude    DECIMAL(8,2)  NULL     COMMENT '海拔(米)',
    report_time TIMESTAMP     NOT NULL COMMENT '上报时间',
    create_time TIMESTAMP     NOT NULL COMMENT '入库时间',
    PRIMARY KEY (id),
    INDEX idx_mobile_pos_dev (tenant_id, device_id, report_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='国标MobilePosition移动位置轨迹表';

-- 8. 扩展告警记录表支持工单处置闭环
ALTER TABLE gb_alarm_record
    ADD COLUMN handle_status     TINYINT      NOT NULL DEFAULT 0 COMMENT '处置状态: 0待处理/1已确认/2误报/3已归档' AFTER snap_url,
    ADD COLUMN handler_name      VARCHAR(64)  NULL     COMMENT '处置人' AFTER handle_status,
    ADD COLUMN handle_time       TIMESTAMP    NULL     COMMENT '处置时间' AFTER handler_name,
    ADD COLUMN handle_remark     VARCHAR(255) NULL     COMMENT '处置备注' AFTER handle_time,
    ADD COLUMN linked_record_url VARCHAR(512) NULL     COMMENT '关联录像/抓拍地址' AFTER handle_remark;

-- 9. 告警联动规则引擎表
CREATE TABLE IF NOT EXISTS gb_alarm_rule (
    id                BIGINT       NOT NULL COMMENT '雪花主键',
    tenant_id         BIGINT       NOT NULL DEFAULT 1 COMMENT '租户ID',
    rule_name         VARCHAR(128) NOT NULL COMMENT '联动规则名称',
    device_id         VARCHAR(32)  NULL     COMMENT '限定设备ID(空表示全部)',
    channel_id        VARCHAR(32)  NULL     COMMENT '限定通道ID(空表示全部)',
    min_priority      INT          NOT NULL DEFAULT 4 COMMENT '触发最高告警级别阈值(1最高~4最低，<=该值即触发)',
    alarm_method      INT          NULL     COMMENT '限定告警方式(空表示全部)',
    auto_cloud_record TINYINT      NOT NULL DEFAULT 1 COMMENT '联动自动开启云端录像',
    auto_snapshot     TINYINT      NOT NULL DEFAULT 0 COMMENT '联动自动触发设备抓拍',
    auto_ptz_preset   INT          NULL     COMMENT '联动调用球机预置位编号',
    auto_tvwall_code  VARCHAR(64)  NULL     COMMENT '联动弹屏目标电视墙编码',
    webhook_url       VARCHAR(512) NULL     COMMENT '联动推送钉钉/企微/第三方Webhook',
    enabled           TINYINT      NOT NULL DEFAULT 1 COMMENT '0禁用/1启用',
    create_time       TIMESTAMP    NOT NULL COMMENT '创建时间',
    update_time       TIMESTAMP    NOT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    INDEX idx_alarm_rule_tenant (tenant_id, enabled)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='告警联动规则引擎表';
