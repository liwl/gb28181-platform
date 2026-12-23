package com.gb28181.sip.processor;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.gb28181.common.util.GbXmlUtils;
import com.gb28181.domain.entity.GbAlarmRecord;
import com.gb28181.domain.entity.GbDevice;
import com.gb28181.domain.entity.GbDeviceChannel;
import com.gb28181.domain.entity.GbMobilePosition;
import com.gb28181.domain.mapper.GbAlarmRecordMapper;
import com.gb28181.domain.mapper.GbDeviceChannelMapper;
import com.gb28181.domain.mapper.GbDeviceMapper;
import com.gb28181.domain.mapper.GbMobilePositionMapper;
import com.gb28181.domain.model.GbRecordItem;
import com.gb28181.sip.event.AlarmReceivedEvent;
import com.gb28181.sip.service.CascadeSipClient;
import com.gb28181.sip.service.RecordInfoResponseRegistry;
import com.gb28181.sip.util.SipMessageHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dom4j.Document;
import org.dom4j.Element;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import javax.sip.RequestEvent;
import javax.sip.message.Request;
import javax.sip.message.Response;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * SIP MESSAGE / NOTIFY 处理器：处理 Keepalive 心跳、Catalog 目录同步、DeviceInfo、RecordInfo 录像检索、Alarm 告警
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MessageRequestProcessor {

    private final SipMessageHelper sipMessageHelper;
    private final GbDeviceMapper deviceMapper;
    private final GbDeviceChannelMapper channelMapper;
    private final GbAlarmRecordMapper alarmRecordMapper;
    private final GbMobilePositionMapper mobilePositionMapper;
    private final RecordInfoResponseRegistry recordInfoRegistry;
    private final ApplicationEventPublisher eventPublisher;
    private final CascadeSipClient cascadeSipClient;

    public void handle(RequestEvent event) throws Exception {
        sipMessageHelper.sendSimpleResponse(event, Response.OK);
        processXmlPayload(event.getRequest());
    }

    public void handleNotify(RequestEvent event) throws Exception {
        sipMessageHelper.sendSimpleResponse(event, Response.OK);
        processXmlPayload(event.getRequest());
    }

    private void processXmlPayload(Request request) {
        byte[] raw = request.getRawContent();
        if (raw == null || raw.length == 0) {
            return;
        }
        String deviceId = sipMessageHelper.extractDeviceId(request);
        GbDevice device = deviceMapper.selectOne(new LambdaQueryWrapper<GbDevice>()
                .eq(GbDevice::getDeviceId, deviceId));
        String fallbackCharset = device != null ? device.getCharset() : "GB2312";

        Document doc = GbXmlUtils.parse(raw, fallbackCharset);
        Element root = doc.getRootElement();
        String rootName = root.getName();
        String cmdType = GbXmlUtils.getText(root, "CmdType");
        if (cmdType == null) {
            return;
        }

        // 若收到的是 Query 报文，说明来自上级国标级联平台的查询（Catalog / DeviceInfo / DeviceStatus）
        if ("Query".equalsIgnoreCase(rootName)) {
            String sn = GbXmlUtils.getText(root, "SN");
            cascadeSipClient.handleParentQuery(deviceId, cmdType, sn);
            return;
        }

        switch (cmdType) {
            case "Keepalive" -> handleKeepalive(device, request);
            case "Catalog" -> handleCatalog(deviceId, root);
            case "DeviceInfo" -> handleDeviceInfo(device, root);
            case "RecordInfo" -> handleRecordInfo(deviceId, root);
            case "Alarm" -> handleAlarm(deviceId, root);
            case "MobilePosition" -> handleMobilePosition(device, deviceId, root);
            default -> log.debug("收到未特殊处理的 MANSCDP 消息: deviceId={}, cmdType={}", deviceId, cmdType);
        }
    }

    private void handleKeepalive(GbDevice device, Request request) {
        if (device == null) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        device.setOnlineStatus(1);
        device.setKeepaliveTime(now);
        device.setRemoteIp(sipMessageHelper.extractRemoteIp(request));
        device.setRemotePort(sipMessageHelper.extractRemotePort(request));
        device.setUpdateTime(now);
        deviceMapper.updateById(device);
        log.debug("收到设备心跳 Keepalive: deviceId={}", device.getDeviceId());
    }

    private void handleDeviceInfo(GbDevice device, Element root) {
        if (device == null) {
            return;
        }
        String name = GbXmlUtils.getText(root, "DeviceName");
        if (name != null && !name.isBlank()) {
            device.setDeviceName(name);
        }
        device.setManufacturer(GbXmlUtils.getText(root, "Manufacturer"));
        device.setModel(GbXmlUtils.getText(root, "Model"));
        device.setFirmware(GbXmlUtils.getText(root, "Firmware"));
        device.setUpdateTime(LocalDateTime.now());
        deviceMapper.updateById(device);
        log.info("同步设备基础信息: deviceId={}, manufacturer={}, model={}",
                device.getDeviceId(), device.getManufacturer(), device.getModel());
    }

    private void handleCatalog(String deviceId, Element root) {
        Element deviceList = root.element("DeviceList");
        if (deviceList == null) {
            return;
        }
        List<Element> items = deviceList.elements("Item");
        LocalDateTime now = LocalDateTime.now();
        for (Element item : items) {
            String channelId = GbXmlUtils.getText(item, "DeviceID");
            if (channelId == null || channelId.isBlank()) {
                continue;
            }
            // 处理下级平台/设备通过 SUBSCRIBE-NOTIFY 上报的增量变更事件 (ADD/DEL/UPDATE/ON/OFF)
            String notifyEvent = GbXmlUtils.getText(item, "Event");
            if ("DEL".equalsIgnoreCase(notifyEvent)) {
                channelMapper.delete(new LambdaQueryWrapper<GbDeviceChannel>()
                        .eq(GbDeviceChannel::getDeviceId, deviceId)
                        .eq(GbDeviceChannel::getChannelId, channelId));
                log.info("收到下级目录 DEL 变更通知，已移除通道: deviceId={}, channelId={}", deviceId, channelId);
                continue;
            }
            GbDeviceChannel channel = channelMapper.selectOne(new LambdaQueryWrapper<GbDeviceChannel>()
                    .eq(GbDeviceChannel::getDeviceId, deviceId)
                    .eq(GbDeviceChannel::getChannelId, channelId));
            boolean isNew = (channel == null);
            if (isNew) {
                channel = new GbDeviceChannel();
                channel.setDeviceId(deviceId);
                channel.setChannelId(channelId);
                channel.setCreateTime(now);
            }
            String chName = GbXmlUtils.getText(item, "Name");
            if (chName != null && !chName.isBlank()) {
                channel.setChannelName(chName);
            }
            String mfg = GbXmlUtils.getText(item, "Manufacturer");
            if (mfg != null) {
                channel.setManufacturer(mfg);
            }
            String mdl = GbXmlUtils.getText(item, "Model");
            if (mdl != null) {
                channel.setModel(mdl);
            }
            String civil = GbXmlUtils.getText(item, "CivilCode");
            if (civil != null) {
                channel.setCivilCode(civil);
            }
            String addr = GbXmlUtils.getText(item, "Address");
            if (addr != null) {
                channel.setAddress(addr);
            }
            String parentId = GbXmlUtils.getText(item, "ParentID");
            if (parentId != null) {
                channel.setParentId(parentId);
            }

            if ("OFF".equalsIgnoreCase(notifyEvent) || "VLOST".equalsIgnoreCase(notifyEvent)) {
                channel.setOnlineStatus(0);
            } else if ("ON".equalsIgnoreCase(notifyEvent)) {
                channel.setOnlineStatus(1);
            } else {
                String statusText = GbXmlUtils.getText(item, "Status");
                channel.setOnlineStatus("ON".equalsIgnoreCase(statusText) || "OK".equalsIgnoreCase(statusText) ? 1 : 0);
            }

            Element info = item.element("Info");
            if (info != null) {
                channel.setPtzType(GbXmlUtils.getInt(info, "PTZType", 3));
            } else if (channel.getPtzType() == null) {
                channel.setPtzType(3);
            }

            channel.setLongitude(parseDecimal(GbXmlUtils.getText(item, "Longitude")));
            channel.setLatitude(parseDecimal(GbXmlUtils.getText(item, "Latitude")));

            String streamNumberList = GbXmlUtils.getText(item, "StreamNumberList");
            if (streamNumberList != null) {
                channel.setStreamNumberList(streamNumberList);
            }
            if (channel.getHasAudio() == null) {
                channel.setHasAudio(1);
            }
            channel.setUpdateTime(now);

            if (isNew) {
                channelMapper.insert(channel);
            } else {
                channelMapper.updateById(channel);
            }
        }
        log.info("同步设备通道目录完成: deviceId={}, 本包通道数={}", deviceId, items.size());
    }

    private void handleRecordInfo(String deviceId, Element root) {
        String sn = GbXmlUtils.getText(root, "SN");
        if (sn == null || sn.isBlank()) {
            return;
        }
        String channelId = GbXmlUtils.getText(root, "DeviceID");
        int sumNum = GbXmlUtils.getInt(root, "SumNum", 0);
        List<GbRecordItem> batch = new ArrayList<>();
        Element recordList = root.element("RecordList");
        if (recordList != null) {
            for (Element item : recordList.elements("Item")) {
                GbRecordItem r = new GbRecordItem();
                r.setDeviceId(deviceId);
                r.setChannelId(GbXmlUtils.getText(item, "DeviceID") != null ? GbXmlUtils.getText(item, "DeviceID") : channelId);
                r.setName(GbXmlUtils.getText(item, "Name"));
                r.setFilePath(GbXmlUtils.getText(item, "FilePath"));
                r.setAddress(GbXmlUtils.getText(item, "Address"));
                String start = GbXmlUtils.getText(item, "StartTime");
                String end = GbXmlUtils.getText(item, "EndTime");
                r.setStartTime(start);
                r.setEndTime(end);
                r.setStartEpochSec(toEpochSeconds(start));
                r.setEndEpochSec(toEpochSeconds(end));
                r.setSecrecy(GbXmlUtils.getInt(item, "Secrecy", 0));
                r.setRecordType(GbXmlUtils.getText(item, "Type"));
                String fileSizeStr = GbXmlUtils.getText(item, "FileSize");
                if (fileSizeStr != null && !fileSizeStr.isBlank()) {
                    try {
                        r.setFileSize(Long.parseLong(fileSizeStr));
                    } catch (NumberFormatException ignored) {
                        // ignore invalid file size
                    }
                }
                batch.add(r);
            }
        }
        recordInfoRegistry.append(sn, sumNum, batch);
        log.info("收到设备录像检索响应 RecordInfo: deviceId={}, sn={}, sumNum={}, batchSize={}",
                deviceId, sn, sumNum, batch.size());
    }

    private void handleAlarm(String deviceId, Element root) {
        GbAlarmRecord record = new GbAlarmRecord();
        record.setDeviceId(deviceId);
        record.setChannelId(GbXmlUtils.getText(root, "DeviceID"));
        record.setAlarmPriority(GbXmlUtils.getInt(root, "AlarmPriority", 4));
        record.setAlarmMethod(GbXmlUtils.getInt(root, "AlarmMethod", 2));
        record.setAlarmDesc(GbXmlUtils.getText(root, "AlarmDescription"));
        record.setAlarmTime(parseGbTime(GbXmlUtils.getText(root, "AlarmTime")));
        record.setCreateTime(LocalDateTime.now());
        alarmRecordMapper.insert(record);
        eventPublisher.publishEvent(new AlarmReceivedEvent(this, record));
        log.info("收到设备告警并已入库推送: deviceId={}, channelId={}, priority={}, desc={}",
                deviceId, record.getChannelId(), record.getAlarmPriority(), record.getAlarmDesc());
    }

    private void handleMobilePosition(GbDevice device, String deviceId, Element root) {
        BigDecimal lng = parseDecimal(GbXmlUtils.getText(root, "Longitude"));
        BigDecimal lat = parseDecimal(GbXmlUtils.getText(root, "Latitude"));
        if (lng == null || lat == null) {
            return;
        }
        String channelId = GbXmlUtils.getText(root, "DeviceID");
        LocalDateTime now = LocalDateTime.now();
        GbMobilePosition pos = new GbMobilePosition();
        pos.setTenantId(device != null && device.getTenantId() != null ? device.getTenantId() : 1L);
        pos.setDeviceId(deviceId);
        pos.setChannelId(channelId);
        pos.setLongitude(lng);
        pos.setLatitude(lat);
        pos.setSpeed(parseDecimal(GbXmlUtils.getText(root, "Speed")));
        pos.setDirection(parseDecimal(GbXmlUtils.getText(root, "Direction")));
        pos.setAltitude(parseDecimal(GbXmlUtils.getText(root, "Altitude")));
        pos.setReportTime(parseGbTime(GbXmlUtils.getText(root, "Time")));
        pos.setCreateTime(now);
        mobilePositionMapper.insert(pos);

        if (channelId != null && !channelId.isBlank()) {
            GbDeviceChannel ch = channelMapper.selectOne(new LambdaQueryWrapper<GbDeviceChannel>()
                    .eq(GbDeviceChannel::getDeviceId, deviceId)
                    .eq(GbDeviceChannel::getChannelId, channelId));
            if (ch != null) {
                ch.setLongitude(lng);
                ch.setLatitude(lat);
                ch.setUpdateTime(now);
                channelMapper.updateById(ch);
            }
        }
        log.debug("收到移动位置上报 MobilePosition: deviceId={}, lng={}, lat={}", deviceId, lng, lat);
    }

    private BigDecimal parseDecimal(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(text.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private LocalDateTime parseGbTime(String text) {
        if (text == null || text.isBlank()) {
            return LocalDateTime.now();
        }
        try {
            return LocalDateTime.parse(text.trim(), DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        } catch (Exception e) {
            return LocalDateTime.now();
        }
    }

    private Long toEpochSeconds(String isoTime) {
        if (isoTime == null || isoTime.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(isoTime.trim(), DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                    .atZone(ZoneId.systemDefault())
                    .toEpochSecond();
        } catch (Exception e) {
            return null;
        }
    }
}
