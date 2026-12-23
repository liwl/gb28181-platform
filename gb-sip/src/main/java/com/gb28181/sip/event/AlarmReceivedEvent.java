package com.gb28181.sip.event;

import com.gb28181.domain.entity.GbAlarmRecord;
import lombok.Getter;
import org.springframework.context.ApplicationEvent;

/**
 * 收到国标设备告警并落库后的应用事件（供 WebSocket 实时推送至前端控制台）
 */
@Getter
public class AlarmReceivedEvent extends ApplicationEvent {

    private final GbAlarmRecord alarmRecord;

    public AlarmReceivedEvent(Object source, GbAlarmRecord alarmRecord) {
        super(source);
        this.alarmRecord = alarmRecord;
    }
}
