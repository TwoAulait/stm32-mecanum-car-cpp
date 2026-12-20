#pragma once
#include "HeadingController.hpp"
#include "LateralController.hpp"
#include "WheelController.hpp"

constexpr float MaximumWheelRpm = 100;

// 应用层读取的控制结果，包括轮速、输出和故障状态。
struct ChassisState {
    WheelSpeeds targetRpm{};
    WheelSpeeds measuredRpm{};
    std::array<int16_t, WheelCount> duty{};
    uint32_t feedbackFaults = 0;
    bool brakeLocked = false;
    bool headingFeedbackActive = false;
    uint8_t wheelFaultMask = 0;
    bool lateralFeedbackActive = false;
    float lateralEstimateM = 0;
    float lateralCorrectionMps = 0;
};

// 保存整车目标和保护状态，并协调四个单轮控制器。
class MecanumChassis {
public:
    void initialize(const EncoderCounts &positions);
    // 请求车身速度。刹车锁定期间忽略运动请求。
    void requestVelocity(const ChassisVelocity &velocity);
    bool hasMotionRequest() const;
    void lockBrake();
    void unlockBrake();
    // 清零输出，是否锁定由调用处决定。
    void brake();
    // 在控制周期内使用反馈更新轮速目标和输出。
    void update(const EncoderCounts &positions, uint32_t elapsedMs, uint32_t nowMs,
                const HeadingSample &headingSample);
    // 供应用层读取状态，写 PWM 由应用层提交给板级接口。
    const ChassisState &state() const { return current; }

private:
    std::array<WheelController, WheelCount> wheels{};
    HeadingController headingController;
    LateralController lateralController;
    ChassisVelocity requestedVelocity{};
    ChassisState current{};
};
