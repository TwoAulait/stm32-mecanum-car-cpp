#pragma once
#include <stdint.h>

// 应用层的目标控制周期，也是输出斜坡的步长基准。
constexpr uint32_t ControlPeriodMs = 10;

// 每个对象只负责一只轮，独立保存测速、积分和失速计时。
class WheelController {
public:
    // 保存标定和启动时的累计计数。
    void initialize(int32_t countsPerTurn, uint32_t position);
    // 用最新读数与目标更新本轮控制，返回带符号的占空比。
    int16_t update(uint32_t position, float targetRpm, uint32_t elapsedMs);
    // 立即清零占空比并重置控制状态。
    void brake();
    // 返回低通滤波后的当前转速。
    float measuredRpm() const { return filteredRpm; }
    // 低反馈持续满 450 ms 时，由底盘统一锁定刹车。
    bool feedbackFailed() const { return missingFeedbackMs >= 450; }

private:
    void updateMeasurement(uint32_t position, float seconds);
    int calculateDuty(float targetRpm, uint32_t elapsedMs);
    int approachDuty(int requestedDuty);

    int32_t countsPerRevolution = 0;
    uint32_t previousPosition = 0;
    float filteredRpm = 0;
    float integral = 0;
    uint32_t missingFeedbackMs = 0;
    int appliedDuty = 0;
};
