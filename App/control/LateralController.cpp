#include "LateralController.hpp"
#include <algorithm>
#include <cmath>

namespace {
constexpr float FullTurnRad = 6.283185307f;
constexpr float PositionGain = 1.5f;
constexpr float MaximumCorrectionMps = 0.020f;
constexpr float MaximumCorrectionFraction = 0.20f;
}

void LateralController::reset()
{
    direction = 0;
    rightM = 0;
}

float LateralController::update(const ChassisVelocity &command,
                                const EncoderCounts &positions, const int32_t countsPerTurn[WheelCount],
                                const HeadingSample &heading, uint32_t nowMs)
{
    // 只修正前进和后退。换向、横移、转向、停车或航向失效时结束本段。
    if (command.forwardMps == 0 || command.rightMps != 0 || command.leftYawRadPerSec != 0
        || !heading.valid || nowMs - heading.sampledAtMs >= HeadingSampleMaxAgeMs
        || !std::isfinite(heading.angleRad)) {
        reset();
        return 0;
    }

    const int requestedDirection = command.forwardMps > 0 ? 1 : -1;
    if (requestedDirection != direction) {
        direction = requestedDirection;
        initialHeading = heading.angleRad;
        previousHeading = heading.angleRad;
        previousPositions = positions;
        rightM = 0;
    }

    const float headingFromStart = std::remainder(heading.angleRad - initialHeading, FullTurnRad);
    // 直接累计每轮脉冲差，避免速度滤波产生的滞后进入位移估计。
    float wheelTravelM[WheelCount]{};
    for (unsigned wheel = 0; wheel < WheelCount; ++wheel) {
        const int32_t pulses = static_cast<int32_t>(positions[wheel] - previousPositions[wheel]);
        wheelTravelM[wheel] = pulses * (FullTurnRad * WheelRadiusM / countsPerTurn[wheel]);
    }
    previousPositions = positions;
    const float forwardM = (wheelTravelM[0] - wheelTravelM[1] - wheelTravelM[2] + wheelTravelM[3]) * 0.25f;
    const float bodyRightM = (wheelTravelM[0] + wheelTravelM[1] + wheelTravelM[2] + wheelTravelM[3]) * 0.25f;

    // 用这个周期中间的航向，把车身位移投影到起步坐标。
    const float headingStep = std::remainder(heading.angleRad - previousHeading, FullTurnRad);
    const float middleHeading = headingFromStart - headingStep * 0.5f;
    previousHeading = heading.angleRad;
    rightM += bodyRightM * std::cos(middleHeading) - forwardM * std::sin(middleHeading);

    // 用位移误差生成横移速度。限幅也随前进或后退速度降低。
    const float speedLimit = std::min(MaximumCorrectionMps, MaximumCorrectionFraction * std::abs(command.forwardMps));
    return std::clamp(-PositionGain * rightM * std::cos(headingFromStart), -speedLimit, speedLimit);
}
