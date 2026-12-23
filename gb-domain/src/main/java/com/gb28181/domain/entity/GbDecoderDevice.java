package com.gb28181.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("gb_decoder_device")
public class GbDecoderDevice {

    @TableId(type = IdType.ASSIGN_ID)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long tenantId;

    private String decoderName;
    private String vendorCode;
    private String hostIp;
    private Integer managePort;
    private String username;
    private String password;
    private Integer outputChannels;
    private String gbDeviceId;
    private Integer onlineStatus;
    private String extConfig;
    private String lastError;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
