package com.gb28181.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 商业 SM2 硬件指纹 License 授权表
 */
@Data
@TableName("sys_license")
public class SysLicense {

    @TableId(type = IdType.ASSIGN_ID)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    private String customerName;
    private String machineFingerprint;
    private Integer maxChannels;
    private Integer maxStreams;
    private String enabledModules;
    private LocalDateTime issueTime;
    private LocalDateTime expireTime;
    private String sm2PublicKey;
    private String sm2Signature;
    private String rawPayload;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
