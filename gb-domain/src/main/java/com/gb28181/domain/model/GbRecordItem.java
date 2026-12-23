package com.gb28181.domain.model;

import lombok.Data;

import java.io.Serializable;

/**
 * 设备端录像检索条目 (GB/T 28181 RecordInfo)
 */
@Data
public class GbRecordItem implements Serializable {

    private String deviceId;
    private String channelId;
    private String name;
    private String filePath;
    private String address;
    private String startTime;
    private String endTime;
    private Long startEpochSec;
    private Long endEpochSec;
    private Integer secrecy;
    /**
     * time / alarm / manual / all
     */
    private String recordType;
    private Long fileSize;
    /**
     * 录像来源: DEVICE(设备端录像) / CLOUD(平台云端MP4录像)
     */
    private String source;
    /**
     * 云端录像直链地址（source=CLOUD 时有效）
     */
    private String playUrl;
}
