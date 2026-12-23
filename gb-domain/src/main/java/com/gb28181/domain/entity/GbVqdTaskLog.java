package com.gb28181.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 视频质量诊断 (VQD) 巡检结果记录表
 */
@Data
@TableName("gb_vqd_task_log")
public class GbVqdTaskLog {

    @TableId(type = IdType.ASSIGN_ID)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long tenantId;

    private String deviceId;
    private String channelId;
    private String channelName;
    private Integer onlineOk;
    /**
     * NORMAL / OFFLINE / BLACK_SCREEN / BRIGHT_ABNORMAL / COLOR_CAST / BLUR / SNAP_FAILED
     */
    private String diagnosisStatus;
    /**
     * 画面综合质量评分 0~100
     */
    private Integer imageScore;
    private BigDecimal brightnessAvg;
    private BigDecimal sharpnessScore;
    private String diagnosisDetail;
    private LocalDateTime checkedTime;
}
