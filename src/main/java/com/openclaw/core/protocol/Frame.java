package com.openclaw.core.protocol;

/**
 * WebSocket 协议帧接口
 *
 * 所有帧类型都实现此接口，确保基本的类型识别和序列化能力。
 *
 * @see RequestFrame
 * @see ResponseFrame
 * @see EventFrame
 */
public interface Frame {
    /**
     * 获取帧类型
     *
     * @return 帧类型：req (请求), res (响应), evt (事件)
     */
    String getType();

    /**
     * 将帧序列化为 JSON 字符串
     *
     * @return JSON 格式的字符串
     */
    String toJson();
}
