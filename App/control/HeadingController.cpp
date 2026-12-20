#include "HeadingController.hpp"
#include <algorithm>
#include <cmath>

namespace {
constexpr float FullTurnRad = 6.283185307f;
// IMU 到货后需根据实车响应验证这两个参数。
constexpr float HeadingGain = 1.0f;
constexpr float MaxCorrectionRadPerSec = 0.35f;
}

// 由目标与估计航向的差计算纠偏角速度，向左为正。
float HeadingController::correctionRadPerSec(
    const HeadingSample &sample, uint32_t nowMs)
{
    // 忽略无效或过期的航向，并清掉目标以便恢复后重新锁定。
    if (!sample.valid || nowMs - sample.sampledAtMs >= HeadingSampleMaxAgeMs
        || !std::isfinite(sample.angleRad)) {
        reset();
        return 0;
    }

    // 首次拿到可用的航向时，记录车头当前角度作为目标。
    if (!hasTarget) {
        targetAngleRad = sample.angleRad;
        hasTarget = true;
    }

    // 取跨越正负 π 时的最短角度差，再限制纠偏角速度。
    const float errorRad = std::remainder(targetAngleRad - sample.angleRad, FullTurnRad);
    return std::clamp(HeadingGain * errorRad, -MaxCorrectionRadPerSec, MaxCorrectionRadPerSec);
}

// 退出航向保持。下次进入平移时会重新记录目标。
void HeadingController::reset()
{
    hasTarget = false;
}
