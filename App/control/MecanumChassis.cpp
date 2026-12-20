#include "MecanumChassis.hpp"

namespace {
// 轮序为左前、右前、左后、右后。符号与编码器反馈坐标一致。
constexpr int32_t CountsPerTurn[WheelCount] = {495, 494, -492, -494};
}

// 清零整车状态，并用当前编码器计数作为第一次测速的基准。
void MecanumChassis::initialize(const EncoderCounts &positions)
{
    current = {};
    requestedVelocity = {};
    headingController.reset();
    lateralController.reset();
    for (unsigned i = 0; i < wheels.size(); ++i) {
        wheels[i].initialize(CountsPerTurn[i], positions[i]);
    }
}

// 立即把四轮目标和输出清零，同时清除积分与航向目标。
void MecanumChassis::brake()
{
    requestedVelocity = {};
    headingController.reset();
    lateralController.reset();
    current.headingFeedbackActive = false;
    current.lateralFeedbackActive = false;
    current.lateralEstimateM = 0;
    current.lateralCorrectionMps = 0;
    current.targetRpm = {};
    current.duty = {};
    for (WheelController &wheel : wheels) {
        wheel.brake();
    }
}

// 锁定与解锁都清零输出，解锁后等待新的目标。
void MecanumChassis::lockBrake()
{
    current.brakeLocked = true;
    brake();
}

void MecanumChassis::unlockBrake()
{
    current.brakeLocked = false;
    current.wheelFaultMask = 0;
    brake();
}

// 底盘接收车身速度，指令来源由任务层管理。
void MecanumChassis::requestVelocity(const ChassisVelocity &velocity)
{
    if (current.brakeLocked) {
        return;
    }
    if (requestedVelocity.forwardMps * velocity.forwardMps <= 0
        || velocity.rightMps != 0 || velocity.leftYawRadPerSec != 0) {
        lateralController.reset();
    }
    requestedVelocity = velocity;
    // 停止或原地旋转时结束航向保持。
    if (velocity.forwardMps == 0 && velocity.rightMps == 0) {
        headingController.reset();
    }
}

bool MecanumChassis::hasMotionRequest() const
{
    return requestedVelocity.forwardMps != 0 || requestedVelocity.rightMps != 0
        || requestedVelocity.leftYawRadPerSec != 0;
}

// 完成一次控制周期。先得到四轮目标，再算每轮输出并检查反馈故障。
void MecanumChassis::update(const EncoderCounts &positions, uint32_t elapsedMs, uint32_t nowMs,
                            const HeadingSample &headingSample)
{
    if (elapsedMs == 0) {
        return;
    }
    // 平移时把航向纠偏加到旋转分量。没有有效航向样本时，纠偏量为零。
    ChassisVelocity velocity = requestedVelocity;
    current.headingFeedbackActive = false;
    if (velocity.forwardMps != 0 || velocity.rightMps != 0) {
        current.headingFeedbackActive = headingSample.valid
            && nowMs - headingSample.sampledAtMs < HeadingSampleMaxAgeMs;
        velocity.leftYawRadPerSec += headingController.correctionRadPerSec(headingSample, nowMs);
    }
    // 航向环提供旋转速度，横移环提供侧向速度，再一起解算四轮。
    current.lateralCorrectionMps = lateralController.update(
        requestedVelocity, positions, CountsPerTurn, headingSample, nowMs);
    current.lateralFeedbackActive = lateralController.isActive();
    current.lateralEstimateM = lateralController.estimatedRightM();
    velocity.rightMps += current.lateralCorrectionMps;
    current.targetRpm = mecanumTargets(velocity, MaximumWheelRpm);

    // 四个单轮控制器各自使用编码器计数、目标转速和实际周期计算占空比。
    bool feedbackFailed = false;
    for (unsigned i = 0; i < wheels.size(); ++i) {
        WheelController &wheel = wheels[i];
        current.duty[i] = wheel.update(positions[i], current.targetRpm[i], elapsedMs);
        current.measuredRpm[i] = wheel.measuredRpm();
        if (wheel.feedbackFailed()) {
            feedbackFailed = true;
            current.wheelFaultMask |= static_cast<uint8_t>(1U << i);
        }
    }
    // 整组输出在返回后才写入硬件，任一轮故障时四轮同时停。
    if (feedbackFailed) {
        ++current.feedbackFaults;
        lockBrake();
    }
}
