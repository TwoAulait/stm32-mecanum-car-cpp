#include "WheelController.hpp"
#include <algorithm>
#include <cmath>

// 保存本轮的标定值与初始计数，并清空测速和控制历史。
void WheelController::initialize(int32_t countsPerTurn, uint32_t position)
{
    brake();
    countsPerRevolution = countsPerTurn;
    previousPosition = position;
    filteredRpm = 0;
}

// 完成一次单轮测速、PI 控制和输出斜坡，返回有符号的占空比百分数。
int16_t WheelController::update(uint32_t position, float targetRpm, uint32_t elapsedMs)
{
    // 测速公式需要有效的每圈计数和时间间隔，无效时将本轮输出清零。
    if (countsPerRevolution == 0 || elapsedMs == 0) {
        brake();
        return 0;
    }
    updateMeasurement(position, elapsedMs * 0.001f);
    int requestedDuty = calculateDuty(targetRpm, elapsedMs);
    return static_cast<int16_t>(approachDuty(requestedDuty));
}

// 将本次脉冲增量换算为 RPM，再低通滤波，减小单周期读数波动。
void WheelController::updateMeasurement(uint32_t position, float seconds)
{
    // 先用无符号计数做差，允许计数器跨零回绕。
    int32_t pulses = static_cast<int32_t>(position - previousPosition);
    previousPosition = position;

    // 脉冲增量除以每圈计数得到转过的圈数，再除以秒数并换算到每分钟。
    float rawRpm = pulses * 60.0f / (countsPerRevolution * seconds);
    constexpr float FilterTimeSeconds = 0.040f;
    float weight = seconds / (FilterTimeSeconds + seconds);
    // 按采样间隔计算权重，只把一部分新读数加到原来的滤波值中。
    filteredRpm += weight * (rawRpm - filteredRpm);
}

// 用前馈给出基本占空比，再用 PI 根据转速误差修正。
int WheelController::calculateDuty(float targetRpm, uint32_t elapsedMs)
{
    constexpr float ProportionalGain = 0.55f;
    constexpr float IntegralGain = 2.5f;
    constexpr float MinimumTargetForStallRpm = 8;
    constexpr float MinimumDutyForStallPercent = 23;
    constexpr float StallFeedbackThresholdRpm = 1;
    // 用方向符号表示正反转，速度计算使用目标转速的绝对值。
    float direction = targetRpm < 0 ? -1.0f : 1.0f;
    float speed = std::abs(targetRpm);
    // 目标接近零或需要反转时先要求减到零，同时清除积分和失速计时。
    if (speed < 1 || appliedDuty * direction < 0) {
        integral = 0;
        missingFeedbackMs = 0;
        return 0;
    }

    // 把实测转速投到目标方向，再计算误差和本周期的积分增量。
    float measuredAlongTarget = direction * filteredRpm;
    float error = speed - measuredAlongTarget;
    // 16 是基础占空比，0.68 是目标每增加 1 RPM 对应的前馈增量。
    float feedforward = 16.0f + 0.68f * speed;
    float proportional = ProportionalGain * error;
    float candidateIntegral = integral + IntegralGain * error * elapsedMs * 0.001f;
    float proposedDuty = feedforward + proportional + candidateIntegral;

    // 饱和时，只接受能让输出回到有效范围的积分变化。
    bool withinRange = proposedDuty > 0 && proposedDuty < 100;
    bool recoveringFromHigh = proposedDuty >= 100 && error < 0;
    bool recoveringFromLow = proposedDuty <= 0 && error > 0;
    if (withinRange || recoveringFromHigh || recoveringFromLow) {
        integral = candidateIntegral;
    }

    // 目标够快、输出已够大而反馈仍过低时，累计这段异常持续时间。
    if (speed >= MinimumTargetForStallRpm
        && direction * appliedDuty >= MinimumDutyForStallPercent
        && measuredAlongTarget < StallFeedbackThresholdRpm) {
        missingFeedbackMs += elapsedMs;
    } else {
        missingFeedbackMs = 0;
    }
    // 将占空比限制到 0% 至 100%，取整后恢复方向符号。
    float duty = std::clamp(feedforward + proportional + integral, 0.0f, 100.0f);
    return static_cast<int>(direction * (duty + 0.5f));
}

// 限制每个控制周期内占空比的变化幅度，使启动、停车和换向更平滑。
int WheelController::approachDuty(int requestedDuty)
{
    // 反转前先减速到零。斜坡步长按满量程和固定控制周期计算。
    if (appliedDuty * requestedDuty < 0) {
        requestedDuty = 0;
    }
    // 加速使用较长的时间，减速使用较短的时间。步长向上取整为整数百分点。
    bool accelerating = std::abs(requestedDuty) > std::abs(appliedDuty);
    int rampMs = accelerating ? 300 : 120;
    int step = (100 * ControlPeriodMs + rampMs - 1) / rampMs;
    appliedDuty = std::clamp(requestedDuty, appliedDuty - step, appliedDuty + step);
    return appliedDuty;
}

// 立即清空积分、失速计时和当前占空比。
void WheelController::brake()
{
    integral = 0;
    missingFeedbackMs = 0;
    appliedDuty = 0;
}
