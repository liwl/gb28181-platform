package com.gb28181.common.util;

/**
 * GB/T 28181 附录 A 标准 8 字节 PTZ 云台控制指令构造器。
 * 指令格式: A5 0F 01 [指令码] [数据1] [数据2] [数据3] [校验码]
 */
public final class PtzCommandBuilder {

    // 方向与变倍指令 (附录 A.3.2)
    public static final int CMD_STOP = 0x00;
    public static final int CMD_RIGHT = 0x01;
    public static final int CMD_LEFT = 0x02;
    public static final int CMD_DOWN = 0x04;
    public static final int CMD_UP = 0x08;
    public static final int CMD_ZOOM_IN = 0x10;
    public static final int CMD_ZOOM_OUT = 0x20;

    // 镜头 FI 指令：光圈与聚焦 (附录 A.3.3)
    public static final int CMD_FOCUS_FAR = 0x41;
    public static final int CMD_FOCUS_NEAR = 0x42;
    public static final int CMD_IRIS_IN = 0x44;
    public static final int CMD_IRIS_OUT = 0x48;

    // 预置位指令 (附录 A.3.4)
    public static final int CMD_PRESET_SET = 0x81;
    public static final int CMD_PRESET_CALL = 0x82;
    public static final int CMD_PRESET_DEL = 0x83;

    // 巡航指令 (附录 A.3.5)
    public static final int CMD_CRUISE_ADD = 0x84;
    public static final int CMD_CRUISE_DEL = 0x85;
    public static final int CMD_CRUISE_SPEED = 0x86;
    public static final int CMD_CRUISE_TIME = 0x87;
    public static final int CMD_CRUISE_START = 0x88;

    // 辅助开关指令：雨刷、灯光等 (附录 A.3.7)
    public static final int CMD_AUX_ON = 0x8C;
    public static final int CMD_AUX_OFF = 0x8D;

    private PtzCommandBuilder() {
    }

    /**
     * 构造方向与变倍指令（支持 8 方向组合，如 CMD_UP | CMD_RIGHT）
     *
     * @param cmdCode   指令码组合
     * @param panSpeed  水平速度 0~255
     * @param tiltSpeed 垂直速度 0~255
     * @param zoomSpeed 变倍速度 0~15
     * @return 16 位大写十六进制指令字符串
     */
    public static String buildMoveCommand(int cmdCode, int panSpeed, int tiltSpeed, int zoomSpeed) {
        int b4 = cmdCode & 0xFF;
        int b5 = clamp(panSpeed, 0, 255);
        int b6 = clamp(tiltSpeed, 0, 255);
        int b7 = (clamp(zoomSpeed, 0, 15) << 4) & 0xF0;
        return encode(b4, b5, b6, b7);
    }

    /**
     * 构造 FI 镜头指令（聚焦 / 光圈控制）
     *
     * @param cmdCode    CMD_FOCUS_FAR / CMD_FOCUS_NEAR / CMD_IRIS_IN / CMD_IRIS_OUT
     * @param focusSpeed 聚焦速度 0~255 (字节 5)
     * @param irisSpeed  光圈速度 0~255 (字节 6)
     */
    public static String buildFiCommand(int cmdCode, int focusSpeed, int irisSpeed) {
        int b4 = cmdCode & 0xFF;
        int b5 = clamp(focusSpeed, 0, 255);
        int b6 = clamp(irisSpeed, 0, 255);
        return encode(b4, b5, b6, 0x00);
    }

    /**
     * 构造停止指令
     */
    public static String buildStopCommand() {
        return encode(CMD_STOP, 0, 0, 0);
    }

    /**
     * 构造预置位操作指令（设置/调用/删除，预置位编号 1~255）
     */
    public static String buildPresetCommand(int presetCmdCode, int presetIndex) {
        int idx = clamp(presetIndex, 1, 255);
        return encode(presetCmdCode & 0xFF, 0x00, idx, 0x00);
    }

    /**
     * 构造巡航启动指令（巡航组号 1~255）
     */
    public static String buildCruiseStartCommand(int groupId) {
        int gid = clamp(groupId, 1, 255);
        return encode(CMD_CRUISE_START, gid, 0x00, 0x00);
    }

    /**
     * 构造辅助开关指令（如 1=雨刷，2=灯光）
     */
    public static String buildAuxCommand(int auxCmdCode, int auxId) {
        int id = clamp(auxId, 1, 255);
        return encode(auxCmdCode & 0xFF, id, 0x00, 0x00);
    }

    private static String encode(int byte4, int byte5, int byte6, int byte7) {
        int b1 = 0xA5;
        int b2 = 0x0F;
        int b3 = 0x01;
        int checksum = (b1 + b2 + b3 + byte4 + byte5 + byte6 + byte7) & 0xFF;
        return String.format("%02X%02X%02X%02X%02X%02X%02X%02X",
                b1, b2, b3, byte4, byte5, byte6, byte7, checksum);
    }

    private static int clamp(int val, int min, int max) {
        return Math.max(min, Math.min(max, val));
    }
}
