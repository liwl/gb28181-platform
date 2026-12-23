package com.gb28181.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 虚拟目录编排树节点表（遵循 GB/T 28181 业务分组 215 / 虚拟组织 216 规范）
 */
@Data
@TableName("gb_catalog_group")
public class GbCatalogGroup {

    @TableId(type = IdType.ASSIGN_ID)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long tenantId;

    /**
     * 20 位国标虚拟目录编码（如 34020000002150000001 / 34020000002160000001）
     */
    private String groupCode;

    /**
     * 目录名称
     */
    private String groupName;

    /**
     * 父节点主键 ID（根节点为 0）
     */
    @JsonSerialize(using = ToStringSerializer.class)
    private Long parentId;

    /**
     * 父节点国标编码（根节点为空或平台域编码）
     */
    private String parentCode;

    /**
     * 所属顶级业务分组编码 (215)
     */
    private String businessGroupId;

    /**
     * 同级排序号
     */
    private Integer sortOrder;

    private String remark;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
