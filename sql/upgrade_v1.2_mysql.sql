-- =============================================================================
-- v1.2 增量升级脚本 (MySQL 8.0)
-- 新增能力：多厂商 SDK / 私有协议设备接入表 (海康/大华/通用RTSP/可扩展厂商)
-- =============================================================================

USE gb28181_platform;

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
