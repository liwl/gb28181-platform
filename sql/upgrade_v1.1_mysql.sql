-- =============================================================================
-- v1.1 增量升级脚本 (MySQL 8.0)
-- 适用场景：已在运行的数据库直接执行本脚本，无需删库重建
-- 新增能力：下级平台接入标识、目录订阅周期、虚拟目录编排树、上级推送目录挂载
-- =============================================================================

USE gb28181_platform;

-- 1. gb_device 增加接入类型 (IPC/NVR/SUB_PLATFORM) 与目录订阅周期
ALTER TABLE gb_device
    ADD COLUMN device_type VARCHAR(32) NOT NULL DEFAULT 'IPC' COMMENT '接入类型: IPC/NVR/SUB_PLATFORM' AFTER device_name,
    ADD COLUMN subscribe_cycle INT NOT NULL DEFAULT 0 COMMENT '目录订阅周期(秒), >0自动订阅' AFTER expires;

-- 2. gb_platform_channel_rel 增加编排目录归属与推送别名
ALTER TABLE gb_platform_channel_rel
    ADD COLUMN group_id BIGINT NULL COMMENT '推送归属编排目录ID' AFTER platform_id,
    ADD COLUMN custom_name VARCHAR(128) NULL COMMENT '推送上级展示别名' AFTER channel_id;

-- 3. 虚拟目录编排树表 (GB/T 28181 215业务分组 / 216虚拟组织)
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

-- 4. 编排目录与物理通道挂载关系表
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
