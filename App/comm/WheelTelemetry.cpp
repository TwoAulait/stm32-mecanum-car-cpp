#include "WheelTelemetry.hpp"
#include "hal/BluetoothSerial.h"
#include <cmath>
#include <cstdio>

// 将 RPM 换算为十分之一 RPM 的整数。例如 22.5 RPM 发成 225。
static int rpmInTenths(float rpm)
{
    return static_cast<int>(std::lround(rpm * 10.0f));
}

// 在串口空闲且距上次尝试满 200 ms 时，准备一帧手机遥测。
void publishWheelSpeeds(const ChassisState &state, const HeadingSample &heading,
                        float gyroZDegreesPerSecond, uint32_t nowMs)
{
    static uint32_t lastReportMs;
    // 串口中断会在函数返回后继续读取这个缓冲区，因此要让它一直有效。
    static char report[208];
    if (BluetoothSerial_IsSending() || nowMs - lastReportMs < 200) {
        return;
    }
    const WheelSpeeds &measured = state.measuredRpm;
    const WheelSpeeds &target = state.targetRpm;
    const std::array<int16_t, WheelCount> &duty = state.duty;
    // 角度和角速度以百分之一度为单位发送，避免在串口帧中使用浮点格式。
    const long headingCentidegrees = heading.valid ? std::lround(heading.angleRad * 5729.57795f) : 0;
    const long gyroCentidegreesPerSecond = heading.valid ? std::lround(gyroZDegreesPerSecond * 100.0f) : 0;
    // 原轮速字段顺序保持一致，航向字段之后追加编码器横移闭环状态。
    int count = std::snprintf(report, sizeof report,
        "@RPM,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%lu,%d,%ld,%ld,%d,%ld,%ld,%d,%u\n",
        rpmInTenths(measured[0]), rpmInTenths(measured[1]),
        rpmInTenths(measured[2]), rpmInTenths(measured[3]),
        rpmInTenths(target[0]), rpmInTenths(target[1]),
        rpmInTenths(target[2]), rpmInTenths(target[3]),
        duty[0], duty[1], duty[2], duty[3],
        static_cast<unsigned long>(state.feedbackFaults), heading.valid ? 1 : 0,
        headingCentidegrees, gyroCentidegreesPerSecond, state.lateralFeedbackActive ? 1 : 0,
        std::lround(state.lateralEstimateM * 1000.0f), std::lround(state.lateralCorrectionMps * 1000.0f),
        state.headingFeedbackActive ? 1 : 0, static_cast<unsigned>(state.wheelFaultMask));
    // 只有整帧装入缓冲区时才发送，避免发送截断的数据。
    lastReportMs = nowMs;
    if (count > 0 && static_cast<size_t>(count) < sizeof report) {
        BluetoothSerial_Send(report, static_cast<uint16_t>(count));
    }
}
