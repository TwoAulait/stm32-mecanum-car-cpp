#include "MecanumKinematics.hpp"
#include <algorithm>
#include <cmath>

// 叠加平移和旋转对各轮的影响，得到四轮目标 RPM。
WheelSpeeds mecanumTargets(const ChassisVelocity &velocity, float maxWheelRpm)
{
    // 先把前进、横移和自旋三个分量分别换算到车轮的 RPM。
    const float forward = velocity.forwardMps / WheelRadiusM * RadiansPerSecondToRpm;
    const float right = velocity.rightMps / WheelRadiusM * RadiansPerSecondToRpm;
    const float turn = velocity.leftYawRadPerSec * CenterToAxlesM / WheelRadiusM
        * RadiansPerSecondToRpm;

    // 轮序为左前、右前、左后、右后。先按车轮朝车头滚动为正。
    WheelSpeeds speeds = {
        forward + right - turn,
        forward - right + turn,
        forward - right - turn,
        forward + right + turn
    };

    // 超过轮速上限时同比缩放，保留平移和旋转的比例。
    float peakRpm = 0;
    for (float speed : speeds) {
        peakRpm = std::max(peakRpm, std::abs(speed));
    }
    if (peakRpm > maxWheelRpm) {
        for (float &speed : speeds) {
            speed *= maxWheelRpm / peakRpm;
        }
    }

    // 转换为现有轮速控制和遥测使用的符号。
    return {speeds[0], -speeds[1], -speeds[2], speeds[3]};
}
